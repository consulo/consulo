// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.component.impl.internal.messagebus;

import consulo.annotation.component.TopicAPI;
import consulo.annotation.component.TopicBroadcastDirection;
import consulo.component.ProcessCanceledException;
import consulo.component.bind.InjectingBinding;
import consulo.component.internal.inject.InjectingContainerOwner;
import consulo.component.internal.inject.TopicBindingLoader;
import consulo.component.messagebus.MessageBus;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.util.collection.*;
import consulo.util.lang.CompoundRuntimeException;
import org.jspecify.annotations.Nullable;
import org.jetbrains.annotations.TestOnly;

import java.lang.reflect.Proxy;
import java.util.Queue;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * @author max
 */
public class MessageBusImpl implements MessageBus, Disposable {
  private static final Logger LOG = Logger.getInstance(MessageBusImpl.class);
  private static final Comparator<MessageBusImpl> MESSAGE_BUS_COMPARATOR = (bus1, bus2) -> ArrayUtil.lexicographicCompare(bus1.myOrder, bus2.myOrder);
  @SuppressWarnings("SSBasedInspection")
  private final ThreadLocal<Queue<DeliveryJob>> myMessageQueue = createThreadLocalQueue();

  /**
   * Root's order is empty
   * Child bus's order is its parent order plus one more element, an int that's bigger than that of all sibling buses that come before
   * Sorting by these vectors lexicographically gives DFS order
   */
  private final int[] myOrder;

  private final ConcurrentMap<Class, Object> myPublishers = new ConcurrentHashMap<>();

  /**
   * This bus's subscribers
   */
  private final ConcurrentMap<Class, List<MessageBusConnectionImpl>> mySubscribers = new ConcurrentHashMap<>();

  /**
   * Caches subscribers for this bus and its children or parent, depending on the topic's broadcast policy
   */
  private final Map<Class, List<MessageBusConnectionImpl>> mySubscriberCache = new ConcurrentHashMap<>();
  private final List<MessageBusImpl> myChildBuses = Lists.newLockFreeCopyOnWriteList();

  
  private volatile MultiMap<String, InjectingBinding> myTopicClassToListenerClass = MultiMap.empty();

  private MessageBusImpl myParentBus;

  private final RootBus myRootBus;

  
  protected final TopicBindingLoader myTopicBindingLoader;

  //is used for debugging purposes
  private final InjectingContainerOwner myOwner;
  private boolean myDisposed;
  private final Disposable myConnectionDisposable;

  private final MessageBusConnectionImpl myLazyConnection;

  public MessageBusImpl(TopicBindingLoader topicBindingLoader, InjectingContainerOwner owner, MessageBusImpl parentBus) {
    myTopicBindingLoader = topicBindingLoader;
    myOwner = owner;
    myConnectionDisposable = Disposable.newDisposable(myOwner.toString());
    myParentBus = parentBus;
    myRootBus = parentBus.myRootBus;
    synchronized (parentBus.myChildBuses) {
      myOrder = parentBus.nextOrder();
      parentBus.myChildBuses.add(this);
    }
    LOG.assertTrue(parentBus.myChildBuses.contains(this));
    myRootBus.clearSubscriberCache();
    // only for project
    myLazyConnection = parentBus.myParentBus == null ? connect() : null;
  }

  // root message bus constructor
  private MessageBusImpl(TopicBindingLoader topicBindingLoader, InjectingContainerOwner owner) {
    myOwner = owner;
    myTopicBindingLoader = topicBindingLoader;
    myConnectionDisposable = Disposable.newDisposable(myOwner.toString());
    myOrder = ArrayUtil.EMPTY_INT_ARRAY;
    myRootBus = (RootBus)this;
    myLazyConnection = connect();
  }

  public void setLazyListeners(MultiMap<String, InjectingBinding> map) {
    if (myTopicClassToListenerClass != MultiMap.<String, InjectingBinding>empty()) {
      throw new IllegalStateException("Already set: " + myTopicClassToListenerClass);
    }
    myTopicClassToListenerClass = concurrentCopy(map);
  }

  /**
   * Publishers of different topics are created at the same time, each one removes its listeners.
   */
  private static MultiMap<String, InjectingBinding> concurrentCopy(MultiMap<String, InjectingBinding> map) {
    MultiMap<String, InjectingBinding> copy = MultiMap.createConcurrent();
    copy.putAllValues(map);
    return copy;
  }

  /**
   * Adds listeners of a plugin loaded at runtime: topics without a publisher yet get them lazily, the others right away.
   */
  public void addLazyListeners(MultiMap<String, InjectingBinding> map) {
    for (Map.Entry<String, Collection<InjectingBinding>> entry : map.entrySet()) {
      Class<?> topicClass = findPublishedTopic(entry.getKey());
      if (topicClass == null) {
        synchronized (this) {
          MultiMap<String, InjectingBinding> lazy = myTopicClassToListenerClass;
          lazy = concurrentCopy(lazy);
          lazy.putValues(entry.getKey(), entry.getValue());
          myTopicClassToListenerClass = lazy;
        }
        continue;
      }

      List<Object> listeners = new ArrayList<>(entry.getValue().size());
      for (InjectingBinding binding : entry.getValue()) {
        try {
          listeners.add(myOwner.getInjectingContainer().getUnbindedInstance(binding.getImplClass(), binding.getParameterTypes(), binding::create));
        }
        catch (ProcessCanceledException e) {
          throw e;
        }
        catch (Throwable e) {
          LOG.error("Cannot create listener", e);
        }
      }

      if (!listeners.isEmpty()) {
        subscribeAll(myLazyConnection != null ? myLazyConnection : connect(), topicClass, listeners);
      }
    }
  }

  /**
   * Removes listeners and topics of a plugin unloaded at runtime.
   */
  public void removeListeners(ClassLoader classLoader) {
    synchronized (this) {
      MultiMap<String, InjectingBinding> lazy = myTopicClassToListenerClass;
      if (lazy != MultiMap.<String, InjectingBinding>empty()) {
        MultiMap<String, InjectingBinding> kept = MultiMap.createConcurrent();
        for (Map.Entry<String, Collection<InjectingBinding>> entry : lazy.entrySet()) {
          for (InjectingBinding binding : entry.getValue()) {
            if (binding.getImplClass().getClassLoader() != classLoader) {
              kept.putValue(entry.getKey(), binding);
            }
          }
        }
        myTopicClassToListenerClass = kept;
      }
    }

    if (myLazyConnection != null) {
      myLazyConnection.removeHandlers(classLoader);
    }
    // handlers of the plugin subscribed through connections of their own, to platform topics too
    Set<MessageBusConnectionImpl> connections = Collections.newSetFromMap(new IdentityHashMap<>());
    for (List<MessageBusConnectionImpl> list : mySubscribers.values()) {
      connections.addAll(list);
    }
    for (MessageBusConnectionImpl connection : connections) {
      connection.removeHandlers(classLoader);
    }
    myPublishers.keySet().removeIf(topic -> topic.getClassLoader() == classLoader);
    mySubscribers.keySet().removeIf(topic -> topic.getClassLoader() == classLoader);
    myRootBus.clearSubscriberCache();
  }

  private static <L> void subscribeAll(MessageBusConnectionImpl connection, Class<L> topicClass, List<Object> listeners) {
    connection.subscribe(topicClass, listeners);
  }

  private @Nullable Class<?> findPublishedTopic(String topicClassName) {
    for (Class<?> topicClass : myPublishers.keySet()) {
      if (topicClassName.equals(topicClass.getCanonicalName())) {
        return topicClass;
      }
    }
    return null;
  }

  @Override
  public MessageBus getParent() {
    return myParentBus;
  }

  @Override
  public String toString() {
    return super.toString() + "; owner=" + myOwner + (myDisposed ? "; disposed" : "");
  }

  /**
   * calculates {@link #myOrder} for the given child bus
   */
  private int[] nextOrder() {
    MessageBusImpl lastChild = ContainerUtil.getLastItem(myChildBuses);

    int lastChildIndex = lastChild == null ? 0 : ArrayUtil.getLastElement(lastChild.myOrder, 0);
    if (lastChildIndex == Integer.MAX_VALUE) {
      LOG.error("Too many child buses");
    }

    return ArrayUtil.append(myOrder, lastChildIndex + 1);
  }

  private void onChildBusDisposed(MessageBusImpl childBus) {
    boolean removed = myChildBuses.remove(childBus);
    Map<MessageBusImpl, Integer> map = myRootBus.myWaitingBuses.get();
    if (map != null) map.remove(childBus);
    myRootBus.clearSubscriberCache();
    LOG.assertTrue(removed);
  }

  private static final class DeliveryJob {
    DeliveryJob(MessageBusConnectionImpl connection, Message message) {
      this.connection = connection;
      this.message = message;
    }

    public final MessageBusConnectionImpl connection;
    public final Message message;

    @Override
    public String toString() {
      return "{ DJob connection:" + connection + "; message: " + message + " }";
    }
  }

  @Override
  
  public MessageBusConnectionImpl connect() {
    return connect(myConnectionDisposable);
  }

  @Override
  
  public MessageBusConnectionImpl connect(Disposable parentDisposable) {
    checkNotDisposed();
    MessageBusConnectionImpl connection = new MessageBusConnectionImpl(this);
    Disposer.register(parentDisposable, connection);
    return connection;
  }

  @Override
  
  public <L> L syncPublisher(Class<L> topicClass) {
    checkNotDisposed();
    @SuppressWarnings("unchecked") L publisher = (L)myPublishers.get(topicClass);
    if (publisher != null) {
      return publisher;
    }

    if (!topicClass.isAnnotationPresent(TopicAPI.class)) {
      throw new IllegalArgumentException(topicClass + " is not annotated by @Topic");
    }

    if (myTopicClassToListenerClass.isEmpty()) {
      Object newInstance = Proxy.newProxyInstance(topicClass.getClassLoader(), new Class[]{topicClass}, new TopicInvocationHandler<>(this, topicClass));
      Object prev = myPublishers.putIfAbsent(topicClass, newInstance);
      //noinspection unchecked
      return (L)(prev == null ? newInstance : prev);
    }
    else {
      // remove is atomic operation, so, even if topic concurrently created and our topic instance will be not used, still, listeners will be added,
      // but problem is that if another topic will be returned earlier, then these listeners will not get fired event
      //noinspection SynchronizationOnLocalVariableOrMethodParameter
      synchronized (topicClass) {
        return subscribeLazyListeners(topicClass, topicClass);
      }
    }
  }

  
  @SuppressWarnings("unchecked")
  private <L> L subscribeLazyListeners(Class<L> topic, Class<L> listenerClass) {
    L publisher = (L)myPublishers.get(topic);
    if (publisher != null) {
      return publisher;
    }

    Collection<InjectingBinding> listenerDescriptors = myTopicClassToListenerClass.remove(listenerClass.getCanonicalName());
    if (listenerDescriptors != null) {
      List<Object> listeners = new ArrayList<>(listenerDescriptors.size());
      for (InjectingBinding binding : listenerDescriptors) {
        try {
          Object listenerImpl = myOwner.getInjectingContainer().getUnbindedInstance(binding.getImplClass(), binding.getParameterTypes(), binding::create);
          listeners.add(listenerImpl);
        }
        catch (ProcessCanceledException e) {
          throw e;
        }
        catch (Throwable e) {
          LOG.error("Cannot create listener", e);
        }
      }

      if (!listeners.isEmpty()) {
        myLazyConnection.subscribe(topic, listeners);
      }
    }

    //noinspection unchecked
    publisher = (L)Proxy.newProxyInstance(listenerClass.getClassLoader(), new Class[]{listenerClass}, new TopicInvocationHandler<>(this, topic));
    myPublishers.put(topic, publisher);
    return publisher;
  }

  @Override
  public void dispose() {
    checkNotDisposed();
    myDisposed = true;

    for (MessageBusImpl childBus : myChildBuses) {
      Disposer.dispose(childBus);
    }

    Disposer.dispose(myConnectionDisposable);
    Queue<DeliveryJob> jobs = myMessageQueue.get();
    if (!jobs.isEmpty()) {
      LOG.error("Not delivered events in the queue: " + jobs);
    }
    myMessageQueue.remove();
    if (myParentBus != null) {
      myParentBus.onChildBusDisposed(this);
      myParentBus = null;
    }
    else {
      myRootBus.myWaitingBuses.remove();
    }
  }

  @Override
  public boolean isDisposed() {
    return myDisposed;
  }

  @Override
  @SuppressWarnings("unchecked")
  public boolean hasSubscribers(Class<?> topic) {
    if (myDisposed) return false;
    // creating the publisher subscribes the lazy listeners of the topic
    syncPublisher((Class<Object>)topic);
    return !getTopicSubscribers(topic).isEmpty();
  }

  @Override
  public boolean hasUndeliveredEvents(Class<?> topic) {
    if (myDisposed) return false;
    if (!isDispatchingAnything()) return false;

    for (MessageBusConnectionImpl connection : getTopicSubscribers(topic)) {
      if (connection.containsMessage(topic)) {
        return true;
      }
    }
    return false;
  }

  private boolean isDispatchingAnything() {
    Map<MessageBusImpl, Integer> waitingBuses = myRootBus.myWaitingBuses.get();
    return waitingBuses != null && !waitingBuses.isEmpty();
  }

  private void checkNotDisposed() {
    if (myDisposed) {
      LOG.error("Already disposed: " + this);
    }
  }

  
  @TestOnly
  String getOwner() {
    return myOwner.toString();
  }

  private void calcSubscribers(Class<?> topicClass, List<? super MessageBusConnectionImpl> result) {
    List<MessageBusConnectionImpl> topicSubscribers = mySubscribers.get(topicClass);
    if (topicSubscribers != null) {
      result.addAll(topicSubscribers);
    }

    TopicAPI annotation = topicClass.getAnnotation(TopicAPI.class);
    if (annotation == null) {
      throw new IllegalArgumentException(topicClass + " is not annotated by @Topic");
    }

    TopicBroadcastDirection direction = annotation.direction();

    if (direction == TopicBroadcastDirection.TO_CHILDREN) {
      for (MessageBusImpl childBus : myChildBuses) {
        childBus.calcSubscribers(topicClass, result);
      }
    }

    if (direction == TopicBroadcastDirection.TO_PARENT && myParentBus != null) {
      myParentBus.calcSubscribers(topicClass, result);
    }
  }

  private void postMessage(Message message) {
    checkNotDisposed();
    List<MessageBusConnectionImpl> topicSubscribers = getTopicSubscribers(message.getTopicClass());
    if (!topicSubscribers.isEmpty()) {
      for (MessageBusConnectionImpl subscriber : topicSubscribers) {
        subscriber.getBus().myMessageQueue.get().offer(new DeliveryJob(subscriber, message));
        subscriber.getBus().notifyPendingJobChange(1);
        subscriber.scheduleMessageDelivery(message);
      }
    }
  }

  
  private List<MessageBusConnectionImpl> getTopicSubscribers(Class<?> topic) {
    List<MessageBusConnectionImpl> topicSubscribers = mySubscriberCache.get(topic);
    if (topicSubscribers == null) {
      topicSubscribers = new ArrayList<>();
      calcSubscribers(topic, topicSubscribers);
      mySubscriberCache.put(topic, topicSubscribers);
      myRootBus.myClearedSubscribersCache = false;
    }
    return topicSubscribers;
  }

  private void notifyPendingJobChange(int delta) {
    ThreadLocal<SortedMap<MessageBusImpl, Integer>> ref = myRootBus.myWaitingBuses;
    SortedMap<MessageBusImpl, Integer> map = ref.get();
    if (map == null) {
      ref.set(map = new TreeMap<>(MESSAGE_BUS_COMPARATOR));
    }
    Integer countObject = map.get(this);
    int count = countObject == null ? 0 : countObject;
    int newCount = count + delta;
    if (newCount > 0) {
      checkNotDisposed();
      map.put(this, newCount);
    }
    else if (newCount == 0) {
      map.remove(this);
    }
    else {
      LOG.error("Negative job count: " + this);
    }
  }

  protected void sendMessage(Message message) {
    pumpMessages();
    postMessage(message);
    pumpMessages();
  }

  private void pumpMessages() {
    checkNotDisposed();
    Map<MessageBusImpl, Integer> map = myRootBus.myWaitingBuses.get();
    if (map != null && !map.isEmpty()) {
      List<MessageBusImpl> liveBuses = new ArrayList<>(map.size());
      for (MessageBusImpl bus : map.keySet()) {
        if (ensureAlive(map, bus)) {

          liveBuses.add(bus);
        }
      }

      if (!liveBuses.isEmpty()) {
        pumpWaitingBuses(liveBuses);
      }
    }
  }

  private static void pumpWaitingBuses(List<? extends MessageBusImpl> buses) {
    List<Throwable> exceptions = null;
    for (MessageBusImpl bus : buses) {
      if (bus.myDisposed) continue;

      exceptions = appendExceptions(exceptions, bus.doPumpMessages());
    }
    rethrowExceptions(exceptions);
  }

  private static List<Throwable> appendExceptions(@Nullable List<Throwable> exceptions, List<? extends Throwable> busExceptions) {
    if (!busExceptions.isEmpty()) {
      if (exceptions == null) exceptions = new ArrayList<>(busExceptions.size());
      exceptions.addAll(busExceptions);
    }
    return exceptions;
  }

  private static void rethrowExceptions(@Nullable List<? extends Throwable> exceptions) {
    if (exceptions == null) return;

    ProcessCanceledException pce = ContainerUtil.findInstance(exceptions, ProcessCanceledException.class);
    if (pce != null) throw pce;

    CompoundRuntimeException.throwIfNotEmpty(exceptions);
  }

  private static boolean ensureAlive(Map<MessageBusImpl, Integer> map, MessageBusImpl bus) {
    if (bus.myDisposed) {
      map.remove(bus);
      LOG.error("Accessing disposed message bus " + bus);
      return false;
    }
    return true;
  }

  
  private List<Throwable> doPumpMessages() {
    Queue<DeliveryJob> queue = myMessageQueue.get();
    List<Throwable> exceptions = Collections.emptyList();
    do {
      DeliveryJob job = queue.poll();
      if (job == null) break;
      notifyPendingJobChange(-1);
      try {
        job.connection.deliverMessage(job.message);
      }
      catch (Throwable e) {
        if (exceptions == Collections.<Throwable>emptyList()) {
          exceptions = new ArrayList<>();
        }
        exceptions.add(e);
      }
    }
    while (true);
    return exceptions;
  }

  void notifyOnSubscription(MessageBusConnectionImpl connection, Class<?> topic) {
    checkNotDisposed();
    List<MessageBusConnectionImpl> topicSubscribers = mySubscribers.get(topic);
    if (topicSubscribers == null) {
      topicSubscribers = Lists.newLockFreeCopyOnWriteList();
      topicSubscribers = Maps.cacheOrGet(mySubscribers, topic, topicSubscribers);
    }

    topicSubscribers.add(connection);

    myRootBus.clearSubscriberCache();
  }

  void clearSubscriberCache() {
    mySubscriberCache.clear();
    for (MessageBusImpl bus : myChildBuses) {
      bus.clearSubscriberCache();
    }
  }

  void notifyConnectionTerminated(MessageBusConnectionImpl connection) {
    for (List<MessageBusConnectionImpl> topicSubscribers : mySubscribers.values()) {
      topicSubscribers.remove(connection);
    }
    if (myDisposed) return;
    myRootBus.clearSubscriberCache();

    Iterator<DeliveryJob> i = myMessageQueue.get().iterator();
    while (i.hasNext()) {
      DeliveryJob job = i.next();
      if (job.connection == connection) {
        i.remove();
        notifyPendingJobChange(-1);
      }
    }
  }

  void deliverSingleMessage() {
    checkNotDisposed();
    DeliveryJob job = myMessageQueue.get().poll();
    if (job == null) return;
    notifyPendingJobChange(-1);
    job.connection.deliverMessage(job.message);
  }

  
  static <T> ThreadLocal<Queue<T>> createThreadLocalQueue() {
    return ThreadLocal.withInitial(ArrayDeque::new);
  }

  <T> void invokeListener(Message<T> message, T handler) throws Throwable {
    message.invoke(handler);
  }

  static final class RootBus extends MessageBusImpl {
    /**
     * Holds the counts of pending messages for all message buses in the hierarchy
     * This field is null for non-root buses
     * The map's keys are sorted by {@link #myOrder}
     * <p>
     * Used to avoid traversing the whole hierarchy when there are no messages to be sent in most of it
     */
    private final ThreadLocal<SortedMap<MessageBusImpl, Integer>> myWaitingBuses = new ThreadLocal<>();

    private volatile boolean myClearedSubscribersCache;

    @Override
    void clearSubscriberCache() {
      if (myClearedSubscribersCache) return;
      super.clearSubscriberCache();
      myClearedSubscribersCache = true;
    }

    RootBus(TopicBindingLoader bindingLoader, InjectingContainerOwner owner) {
      super(bindingLoader, owner);
    }
  }
}
