/*
 * Copyright 2013-2019 consulo.io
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
package consulo.web.internal.startup;

import com.vaadin.base.devserver.BrowserLiveReloadAccessorImpl;
import com.vaadin.base.devserver.DevModeHandlerManagerImpl;
import com.vaadin.base.devserver.startup.DevModeStartupListener;
import com.vaadin.flow.di.LookupInitializer;
import com.vaadin.flow.server.VaadinServletContext;
import com.vaadin.flow.server.startup.LookupServletContainerInitializer;
import com.vaadin.flow.server.startup.VaadinAppShellInitializer;
import com.vaadin.flow.server.startup.VaadinInitializerException;
import consulo.application.Application;
import consulo.application.ApplicationManager;
import consulo.application.impl.internal.start.ApplicationStarter;
import consulo.application.impl.internal.start.CommandLineArgs;
import consulo.application.impl.internal.start.StartupUtil;
import consulo.application.internal.start.StartupActionScriptManager;
import consulo.application.util.concurrent.AppExecutorUtil;
import consulo.container.boot.ContainerPathManager;
import consulo.container.boot.ContainerStartup;
import consulo.container.util.StatCollector;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.util.collection.ContainerUtil;
import consulo.web.internal.servlet.*;
import consulo.web.main.WebApplicationStarter;
import jakarta.servlet.Servlet;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.annotation.WebServlet;
import jakarta.websocket.server.ServerEndpointConfig;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.ee11.websocket.jakarta.server.config.JakartaWebSocketServletContainerInitializer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.util.resource.ResourceFactory;

import java.io.IOException;
import java.net.URL;
import java.util.*;

/**
 * @author VISTALL
 * @since 2019-08-08
 */
public class WebContainerStartup implements ContainerStartup {
    @WebServlet(urlPatterns = "/*")
    public static class RootUIServlet extends UIServlet {
        public RootUIServlet() {
            super(RootUIBuilder::new, "/");
        }
    }

    @Override
    public ContainerPathManager createPathManager(Map<String, Object> args) {
        return new WebContainerPathManager();
    }

    @Override
    public void run(Map<String, Object> map) {
        StatCollector stat = (StatCollector) map.get(STAT_COLLECTOR);
        String[] args = (String[]) map.get(ARGS);

        StartupUtil.initializeLogger();

        Integer port = Integer.getInteger("consulo.web.port", 8080);

        Server server = new Server(port);

        ServletContextHandler handler = new ServletContextHandler("/", ServletContextHandler.SESSIONS | ServletContextHandler.SECURITY);
        handler.setClassLoader(getClass().getClassLoader());
        handler.getSessionHandler().setMaxInactiveInterval(Integer.MAX_VALUE);

        List<URL> urls = new ArrayList<>();
        try {
            Enumeration<URL> resources = getClass().getClassLoader().getResources("META-INF/resources/");
            while (resources.hasMoreElements()) {
                urls.add(resources.nextElement());
            }
        }
        catch (IOException ignored) {
        }

        ResourceFactory resourceFactory = ResourceFactory.of(handler);
        handler.setBaseResource(ResourceFactory.combine(ContainerUtil.map(urls, resourceFactory::newResource)));

        // the defaults of the container kill the push channel: a text message is capped at 64k while one update of
        // a whole ide frame is far past that - the socket is closed as 1009 with the message lost - and the idle
        // timeout of 30 seconds runs out under the 60 second heartbeat, so the socket also dies in every quiet
        // spell. a lost push is never resent, the client waits for the missing message and quietly defers every
        // one after it, which reads as a frame that simply never appears
        JakartaWebSocketServletContainerInitializer.configure(handler, (servletContext, serverContainer) -> {
            serverContainer.setDefaultMaxTextMessageBufferSize(50 * 1024 * 1024);
            serverContainer.setDefaultMaxSessionIdleTimeout(5 * 60 * 1000L);

            ServerEndpointConfig.Configurator webServerPageConfigurator = new ServerEndpointConfig.Configurator() {
                @Override
                public <T> T getEndpointInstance(Class<T> endpointClass) {
                    return endpointClass.cast(new WebServerPageEndpoint(servletContext));
                }
            };
            serverContainer.addEndpoint(
                ServerEndpointConfig.Builder.create(WebServerPageEndpoint.class, WebServerPageEndpoint.PATH)
                    .configurator(webServerPageConfigurator)
                    .build()
            );
        });
        Set<Class<?>> classes = new HashSet<>();
        classes.addAll(LookupInitializer.getDefaultImplementations());
        classes.add(LookupInitializer.class);
        classes.add(ConsuloAppShellConfigurator.class);
        classes.add(VaadinRootLayout.class);

        boolean enableDevMode = false;// ApplicationProperties.isInSandbox()
        if (enableDevMode) {
            classes.add(DevModeHandlerManagerImpl.class);
            classes.add(BrowserLiveReloadAccessorImpl.class);
        }

        handler.addServletContainerInitializer(new LookupServletContainerInitializer(), classes.toArray(Class[]::new));
        handler.addEventListener(new VaadinAppShellInitializer() {
            @Override
            public void contextInitialized(ServletContextEvent sce) {
                initialize(classes, new VaadinServletContext(sce.getServletContext()));
            }
        });

        if (enableDevMode) {
            handler.addEventListener(new DevModeStartupListener() {
                @Override
                public void contextInitialized(ServletContextEvent ctx) {
                    try {
                        initialize(classes, new VaadinServletContext(ctx.getServletContext()));
                    }
                    catch (VaadinInitializerException e) {
                        throw new RuntimeException(e);
                    }
                }
            });
        }
        server.setHandler(handler);

        registerServlets(handler);

        Logger logger = Logger.getInstance(WebContainerStartup.class);

        try {
            server.start();

            new Thread(() -> {
                logger.info("Starting at port: " + port);
                startApplication(stat, args);
            }, "Consulo App Start").start();
        }
        catch (Exception e) {
           logger.error(e);
        }
    }

    private void startApplication(StatCollector stat, String[] args) {
        ApplicationStarter.installExceptionHandler(() -> Logger.getInstance(WebContainerStartup.class));

        try {
            StartupActionScriptManager.executeActionScript();
        }
        catch (IOException e) {
            Logger.getInstance(WebContainerStartup.class).error(e);
            return;
        }

        Runnable appInitializeMark = stat.mark(StatCollector.APP_INITIALIZE);

        StartupUtil.prepareAndStart(args, stat, WebImportantFolderLocker::new, CommandLineArgs::new, (newConfigFolder, commandLineArgs) -> {
            ApplicationStarter starter = new WebApplicationStarter(commandLineArgs, stat);

            AppExecutorUtil.getAppExecutorService().execute(() -> starter.run(stat, appInitializeMark, newConfigFolder));
        });
    }

    private void registerServlets(ServletContextHandler handler) {
        List<Class<? extends Servlet>> classes =
            List.of(RootUIServlet.class, UIIconServlet.class, WebFontServlet.class, BuiltInWebServerServlet.class);

        for (Class<? extends Servlet> servletClass : classes) {
            WebServlet declaredAnnotation = servletClass.getDeclaredAnnotation(WebServlet.class);

            String[] urls = declaredAnnotation.urlPatterns();

            int i = 0;
            for (String url : urls) {
                ServletHolder servletHolder = handler.addServlet(servletClass, url);
                servletHolder.setInitOrder(++i);
            }

            System.out.println(servletClass.getName() + " registered to: " + Arrays.asList(urls));
        }
    }

    @Override
    public void destroy() {
        Application application = ApplicationManager.getApplication();
        if (application != null) {
            Disposer.dispose(application);
        }
    }
}
