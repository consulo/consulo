/*
 * Copyright 2000-2014 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.component.impl.internal;

import consulo.annotation.component.ComponentProfiles;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.annotation.component.TopicAPI;
import consulo.application.ApplicationProperties;
import consulo.component.ComponentManager;
import consulo.component.ComponentManagerDisposedException;
import consulo.component.bind.InjectingBinding;
import consulo.component.extension.ExtensionPoint;
import consulo.component.impl.internal.messagebus.MessageBusFactory;
import consulo.component.impl.internal.messagebus.MessageBusImpl;
import consulo.component.internal.ComponentBinding;
import consulo.component.internal.NewExtensionAreaImpl;
import consulo.component.internal.inject.*;
import consulo.component.messagebus.MessageBus;
import consulo.component.util.PluginExceptionUtil;
import consulo.container.plugin.PluginDescriptor;
import consulo.container.plugin.PluginManager;
import consulo.container.util.StatCollector;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.platform.Platform;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.MultiMap;
import consulo.util.dataholder.UserDataHolderBase;
import consulo.util.lang.BitUtil;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineContext;
import consulo.util.lang.ThreeState;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * @author mike
 */
public abstract class BaseComponentManager extends UserDataHolderBase implements ComponentManager, Disposable {
    private static final Logger LOG = Logger.getInstance(BaseComponentManager.class);

    private static final Set<BaseComponentManager> ourLiveManagers = Collections.newSetFromMap(new WeakHashMap<>());

    private volatile InjectingContainer myInjectingContainer;

    private MessageBusImpl myMessageBus;

    protected final ComponentManager myParent;

    private final BooleanSupplier myDisposedCondition = this::isDisposed;

    private boolean myNotLazyStepFinished;

    
    private final String myName;

    private List<Class> myNotLazyServices = new ArrayList<>();

    private Map<Class<?>, Object> myChecker = new ConcurrentHashMap<>();

    private final ThreadLocal<Class<?>> myCurrentNotLazyServiceClass = new ThreadLocal<>();

    private volatile ThreeState myDisposeState = ThreeState.NO;

    private NewExtensionAreaImpl myExtensionArea;

    private final ComponentScope myComponentScope;

    
    private final ComponentBinding myComponentBinding;

    private Supplier<ThreeState> myDisposedState = () -> {
        return myDisposeState;
    };

    protected BaseComponentManager(@Nullable ComponentManager parent,
                                   String name,
                                   @Nullable ComponentScope componentScope,
                                   ComponentBinding componentBinding,
                                   boolean buildInjectionContainer) {
        myParent = parent;
        myName = name;
        myComponentScope = componentScope;
        myComponentBinding = componentBinding;

        if (buildInjectionContainer) {
            buildInjectingContainer();
        }
    }

    protected void buildInjectingContainer() {
        myMessageBus = MessageBusFactory.newMessageBus(myComponentBinding.topicBindingLoader(), this, myParent == null ? null : myParent.getMessageBus());

        MultiMap<String, InjectingBinding> mapByTopic = new MultiMap<>();

        fillListenerDescriptors(mapByTopic);

        myMessageBus.setLazyListeners(mapByTopic);

        myExtensionArea = new NewExtensionAreaImpl(this, myComponentBinding, getComponentScope(), this::checkCanceled, this::getApplication);

        myExtensionArea.registerFromInjectingBinding(getComponentScope());

        InjectingContainer root = findRootContainer();

        InjectingContainerBuilder builder = myParent == null ? root.childBuilder() : myParent.getInjectingContainer().childBuilder();

        registerServices(builder);

        loadServices(myNotLazyServices, builder);

        bootstrapInjectingContainer(builder);

        builder.coroutineContext(this::createCoroutineContext);

        myInjectingContainer = builder.build();

        synchronized (ourLiveManagers) {
            ourLiveManagers.add(this);
        }
    }

    /**
     * Managers which are built and not disposed, parents before children.
     */
    public static List<BaseComponentManager> getLiveManagers() {
        List<BaseComponentManager> managers;
        synchronized (ourLiveManagers) {
            managers = new ArrayList<>(ourLiveManagers);
        }
        managers.sort(Comparator.comparingInt(BaseComponentManager::getDepth));
        return managers;
    }

    private int getDepth() {
        int depth = 0;
        ComponentManager parent = myParent;
        while (parent != null) {
            depth++;
            parent = parent.getParent();
        }
        return depth;
    }

    /**
     * Binds services of a plugin loaded at runtime into the built container.
     *
     * @return the not lazy services, to create once every manager has the services bound
     */
    public List<Class> bindPluginServices(Map<String, List<InjectingBinding>> bindings) {
        InjectingContainer container = myInjectingContainer;
        if (container == null || bindings.isEmpty()) {
            return List.of();
        }

        List<Class> notLazyServices = new ArrayList<>();
        InjectingContainerBuilder builder = container.appendBuilder();
        loadServices(bindings, notLazyServices, builder);
        builder.build();
        return notLazyServices;
    }

    public void initPluginServices(List<Class> notLazyServices) {
        InjectingContainer container = myInjectingContainer;
        if (container == null) {
            return;
        }

        for (Class serviceClass : notLazyServices) {
            try {
                container.getInstance(serviceClass);
            }
            catch (Throwable e) {
                LOG.error("Fail to create service " + serviceClass.getName(), e);
            }
        }
    }

    /**
     * Subscribes topic listeners of a plugin loaded at runtime.
     */
    public void topicBindingsAdded(Map<String, List<InjectingBinding>> bindings) {
        MessageBusImpl messageBus = myMessageBus;
        if (messageBus == null || bindings.isEmpty()) {
            return;
        }

        MultiMap<String, InjectingBinding> mapByTopic = new MultiMap<>();
        for (Map.Entry<String, List<InjectingBinding>> entry : bindings.entrySet()) {
            for (InjectingBinding binding : entry.getValue()) {
                if (InjectingBindingHolderImpl.isValid(binding, getProfiles())) {
                    mapByTopic.putValue(entry.getKey(), binding);
                }
            }
        }

        messageBus.addLazyListeners(mapByTopic);
    }

    /**
     * Rebuilds the extension points of the given api classes, after a plugin added or removed its bindings.
     */
    public void extensionBindingsChanged(Set<String> apiClassNames, @Nullable ClassLoader unloadedClassLoader) {
        NewExtensionAreaImpl extensionArea = myExtensionArea;
        if (extensionArea != null) {
            extensionArea.bindingsChanged(apiClassNames, unloadedClassLoader);
        }
    }

    /**
     * Removes listeners and services of a plugin unloaded at runtime, the created services are disposed.
     */
    public void unloadPlugin(ClassLoader classLoader) {
        MessageBusImpl messageBus = myMessageBus;
        if (messageBus != null) {
            messageBus.removeListeners(classLoader);
        }

        InjectingContainer container = myInjectingContainer;
        if (container != null) {
            for (Object instance : container.removeBindings(classLoader)) {
                if (instance instanceof Disposable disposable) {
                    Disposer.dispose(disposable);
                }
            }
        }

        myChecker.keySet().removeIf(type -> type.getClassLoader() == classLoader);
        myNotLazyServices.removeIf(type -> type.getClassLoader() == classLoader);

        // plugins cache their objects in the user data of the application or a project
        removeUserDataIf(value -> value.getClass().getClassLoader() == classLoader);
    }

    /**
     * The context asynchronous instance creation runs in. Evaluated lazily, since this is reached from the
     * constructor, before the state store exists. A manager without one inherits the parent container's.
     */
    protected @Nullable CoroutineContext createCoroutineContext() {
        return null;
    }

    public abstract ComponentManager getApplication();

    @Override
    public @Nullable ComponentManager getParent() {
        return myParent;
    }

    @Override
    public int getProfiles() {
        int profiles = ComponentProfiles.PRODUCTION;
        if (ApplicationProperties.isInSandbox() || ApplicationProperties.isInternal()) {
            profiles = BitUtil.set(profiles, ComponentProfiles.SANDBOX, true);
        }
        return profiles;
    }

    
    @Override
    public final Supplier<ThreeState> getDisposeState() {
        return myDisposedState;
    }

    
    protected InjectingContainer findRootContainer() {
        InjectingContainer root;
        String jdkModuleMain = Platform.current().jvm().getRuntimeProperty("jdk.module.main");
        if (jdkModuleMain != null) {
            PluginDescriptor plugin = PluginManager.getPlugin(getClass());
            assert plugin != null;
            ModuleLayer moduleLayer = plugin.getModuleLayer();
            assert moduleLayer != null;
            root = InjectingContainer.root(moduleLayer);
        }
        else {
            root = InjectingContainer.root(getClass().getClassLoader());
        }
        return root;
    }

    protected void fillListenerDescriptors(MultiMap<String, InjectingBinding> mapByTopic) {
        InjectingBindingHolder holder = myComponentBinding.injectingBindingLoader().getHolder(TopicAPI.class, getComponentScope());

        for (Collection<InjectingBinding> bindings : holder.getBindings().values()) {
            for (InjectingBinding binding : bindings) {
                if (InjectingBindingHolderImpl.isValid(binding, getProfiles())) {
                    mapByTopic.put(binding.getApiClassName(), bindings);
                }
            }
        }
    }

    protected void registerServices(InjectingContainerBuilder builder) {

    }

    protected void bootstrapInjectingContainer(InjectingContainerBuilder builder) {
        builder.bind(ComponentBinding.class).to(myComponentBinding);
    }

    private void reportNotResolvedBindings(String apiClassName, Collection<InjectingBinding> bindings, int profiles) {
        List<InjectingBinding> validBindings = new ArrayList<>();
        for (InjectingBinding binding : bindings) {
            if (InjectingBindingHolderImpl.isValid(binding, profiles)) {
                validBindings.add(binding);
            }
        }

        if (validBindings.size() > 1) {
            LOG.error("There are " + validBindings.size() + " valid bindings of " + apiClassName
                + ", but a service allows only one, or one which overrides the others " + validBindings);
        }
        else if (!BitUtil.isSet(profiles, ComponentProfiles.LIGHT_TEST)) {
            LOG.error("There no valid binding of " + apiClassName + " " + bindings);
        }
    }

    protected void loadServices(List<Class> notLazyServices, InjectingContainerBuilder builder) {
        InjectingBindingHolder holder = myComponentBinding.injectingBindingLoader().getHolder(ServiceAPI.class, getComponentScope());

        loadServices(holder.getBindings(), notLazyServices, builder);
    }

    @SuppressWarnings("unchecked")
    private void loadServices(Map<String, List<InjectingBinding>> bindings, List<Class> notLazyServices, InjectingContainerBuilder builder) {
        int profiles = getProfiles();

        for (Map.Entry<String, List<InjectingBinding>> entry : bindings.entrySet()) {
            Collection<InjectingBinding> listOfBindings = entry.getValue();
            try {
                InjectingBinding injectingBinding = InjectingBindingHolderImpl.findValid(listOfBindings, profiles);
                if (injectingBinding == null) {
                    reportNotResolvedBindings(entry.getKey(), listOfBindings, profiles);
                    continue;
                }

                InjectingKey<Object> key = InjectingKey.of(injectingBinding.getApiClass());
                InjectingKey<Object> implKey = InjectingKey.of(injectingBinding.getImplClass());

                InjectingPoint<Object> point = builder.bind(key);
                // bind to impl class
                point.to(implKey);
                // require singleton
                point.forceSingleton();
                // remap object initialization
                point.factory(objectProvider -> runServiceInitialize(injectingBinding, objectProvider::get));

                point.constructorParameterTypes(injectingBinding.getParameterTypes());
                point.constructorFactory(injectingBinding::create);

                point.injectListener(new PostInjectListener<>() {
                    @Override
                    public void afterInject(long time, Object instance) {
                        registerInstance(instance);

                        initializeIfStorableComponent(instance, true, injectingBinding.isLazy());
                    }

                    @Override
                    public Coroutine<?, ?> afterInjectAsync(long time, Object instance) {
                        registerInstance(instance);

                        return initializeIfStorableComponentAsync(instance, true, injectingBinding.isLazy());
                    }

                    private void registerInstance(Object instance) {
                        if (myChecker.containsKey(key.getTargetClass())) {
                            throw new IllegalArgumentException("Duplicate init of " + key.getTargetClass());
                        }
                        myChecker.put(key.getTargetClass(), instance);

                        if (instance instanceof Disposable) {
                            Disposer.register(BaseComponentManager.this, (Disposable) instance);
                        }
                    }
                });

                if (!injectingBinding.isLazy()) {
                    // if service is not lazy - add it for init at start
                    notLazyServices.add(key.getTargetClass());
                }
            }
            catch (Throwable e) {
                LOG.error(e);
            }
        }
    }

    protected <T> T runServiceInitialize(InjectingBinding binding, Supplier<T> runnable) {
        Class<?> current = myCurrentNotLazyServiceClass.get();

        if (!myNotLazyStepFinished && !binding.isLazy() && current != null) {
            if (!Objects.equals(binding.getApiClass(), current) && InjectingContainer.LOG_INJECTING_PROBLEMS) {
                LOG.warn(new IllegalAccessException("Initializing not lazy service [" + binding.getApiClass().getName() + "] from another service [" + current + "]"));
            }
        }
        return runnable.get();
    }

    
    public final ComponentScope getComponentScope() {
        return myComponentScope;
    }

    public boolean initializeIfStorableComponent(Object component, boolean service, boolean lazy) {
        return false;
    }

    /**
     * Asynchronous form of {@link #initializeIfStorableComponent}, returned as a step of the creating chain so
     * that a component loading its state through coroutines never blocks the creating thread.
     */
    public Coroutine<?, ?> initializeIfStorableComponentAsync(Object component, boolean service, boolean lazy) {
        initializeIfStorableComponent(component, service, lazy);
        return Coroutine.empty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public void initNotLazyServices() {
        try {
            if (myNotLazyStepFinished) {
                throw new IllegalArgumentException("Injector already build");
            }

            Object progressIndicator = initProgressIndicatorForLazyServices();

            StatCollector stat = new StatCollector();

            AtomicInteger i = new AtomicInteger(0);
            myNotLazyServices.parallelStream().forEach(serviceClass -> {
                try {
                    myCurrentNotLazyServiceClass.set(serviceClass);

                    checkCanceledAndChangeProgress(progressIndicator, i.get(), myNotLazyServices.size());

                    stat.markWith(serviceClass.getName(), () -> getInstance(serviceClass));  // init it
                }
                catch (Throwable t) {
                    PluginExceptionUtil.logPluginError(LOG, t.getMessage(), t, serviceClass);
                }
                finally {
                    myCurrentNotLazyServiceClass.remove();
                    
                    i.incrementAndGet();
                }
            });

            if (i.get() != 0) {
                stat.dump(getClass().getSimpleName() + " not lazy services initialize", LOG::info);
            }
        }
        finally {
            myNotLazyStepFinished = true;
        }
    }

    protected void checkCanceledAndChangeProgress(@Nullable Object progressIndicator, int pos, int maxPos) {
        checkCanceled();
    }

    protected @Nullable Object initProgressIndicatorForLazyServices() {
        return null;
    }

    @Override
    public int getNotLazyServicesCount() {
        return myNotLazyServices.size();
    }

    
    @Override
    public MessageBus getMessageBus() {
        if (myMessageBus == null) {
            throw throwDisposed();
        }
        return myMessageBus;
    }

    @Override
    public <T> @Nullable T getInstanceIfCreated(Class<T> clazz) {
        if (myInjectingContainer == null) {
            throw throwDisposed();
        }
        return getInjectingContainer().getInstanceIfCreated(clazz);
    }

    
    @Override
    public <T> T getInstance(Class<T> clazz) {
        if (myInjectingContainer == null) {
            throw throwDisposed();
        }
        return getInjectingContainer().getInstance(clazz);
    }

    
    @Override
    public InjectingContainer getInjectingContainer() {
        InjectingContainer container = myInjectingContainer;
        if (container == null || myDisposeState == ThreeState.YES) {
            throw throwDisposed();
        }
        return container;
    }

    
    private RuntimeException throwDisposed() {
        checkCanceled();
        return new ComponentManagerDisposedException("Already disposed: " + this);
    }

    protected void checkCanceled() {
    }

    
    @Override
    public <T> ExtensionPoint<T> getExtensionPoint(Class<T> extensionClass) {
        if (myExtensionArea == null) {
            throw throwDisposed();
        }
        
        return myExtensionArea.getExtensionPoint(extensionClass);
    }

    @Override
    
    public BooleanSupplier getDisposed() {
        return myDisposedCondition;
    }

    @Override
    public boolean isDisposed() {
        return myDisposeState == ThreeState.YES;
    }

    protected boolean logSlowComponents() {
        return LOG.isDebugEnabled();
    }

    @Override
    public void dispose() {
        myDisposeState = ThreeState.UNSURE;

        synchronized (ourLiveManagers) {
            ourLiveManagers.remove(this);
        }

        if (myMessageBus != null) {
            Disposer.dispose((Disposable) myMessageBus);
            myMessageBus = null;
        }

        myExtensionArea = null;

        InjectingContainer injectingContainer = myInjectingContainer;
        myInjectingContainer = null;
        injectingContainer.dispose();

        myNotLazyStepFinished = false;
        myNotLazyServices.clear();

        myDisposeState = ThreeState.YES;
    }

    @Override
    public String toString() {
        return myName;
    }
}
