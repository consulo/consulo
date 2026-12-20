package consulo.builtinWebServer.impl;

import com.google.common.net.InetAddresses;
import consulo.annotation.component.ServiceImpl;
import consulo.application.Application;
import consulo.application.impl.internal.start.ImportantFolderLocker;
import consulo.application.impl.internal.start.StartupUtil;
import consulo.builtinWebServer.BuiltInServerManager;
import consulo.builtinWebServer.custom.CustomPortServerManager;
import consulo.builtinWebServer.http.HttpRequest;
import consulo.builtinWebServer.impl.http.BuiltInServer;
import consulo.builtinWebServer.impl.http.ImportantFolderLockerViaBuiltInServer;
import consulo.builtinWebServer.impl.http.SubServer;
import consulo.builtinWebServer.localize.BuiltInServerLocalize;
import consulo.disposer.Disposable;
import consulo.disposer.Disposer;
import consulo.logging.Logger;
import consulo.project.ui.notification.NotificationDisplayType;
import consulo.project.ui.notification.NotificationGroup;
import consulo.project.ui.notification.NotificationService;
import consulo.util.io.NetUtil;
import consulo.util.io.Url;
import consulo.util.io.Urls;
import consulo.util.lang.StringUtil;
import consulo.util.lang.function.ThrowingFunction;
import io.netty.channel.oio.OioEventLoopGroup;
import io.netty.resolver.HostsFileEntriesResolver;
import io.netty.resolver.ResolvedAddressTypes;
import org.jspecify.annotations.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URLConnection;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

@Singleton
@ServiceImpl
public class BuiltInServerManagerImpl extends BuiltInServerManager {
    private static final Logger LOG = Logger.getInstance(BuiltInServerManager.class);

    public static final NotificationGroup NOTIFICATION_GROUP =
        new NotificationGroup("builtInServer", BuiltInServerLocalize.settingBuiltinServerCategoryLabel(), NotificationDisplayType.STICKY_BALLOON, true);

    public static final String PROPERTY_RPC_PORT = "consulo.rpc.port";
    private static final int PORTS_COUNT = 20;

    private final AtomicBoolean started = new AtomicBoolean(false);
    private final Application myApplication;
    private final NotificationService myNotificationService;

    private @Nullable BuiltInServer server;

    @Inject
    public BuiltInServerManagerImpl(Application application, NotificationService notificationService) {
        myApplication = application;
        myNotificationService = notificationService;
        startServerInPooledThread();
    }

    @Override
    public int getPort() {
        return server == null ? getDefaultPort() : server.getPort();
    }

    @Override
    public BuiltInServerManager waitForStart() {
        Future<?> serverStartFuture = startServerInPooledThread();
        if (serverStartFuture != null) {
            LOG.assertTrue(myApplication.isUnitTestMode() || !myApplication.isDispatchThread());
            try {
                serverStartFuture.get();
            }
            catch (InterruptedException | ExecutionException ignored) {
            }
        }
        return this;
    }

    private int getDefaultPort() {
        if (System.getProperty(PROPERTY_RPC_PORT) == null) {
            // Default port will be occupied by main idea instance - define the custom default to avoid searching of free port
            return myApplication.isUnitTestMode() ? 62252 : 62242;
        }
        else {
            return Integer.parseInt(System.getProperty(PROPERTY_RPC_PORT));
        }
    }

    private Future<?> startServerInPooledThread() {
        if (!started.compareAndSet(false, true)) {
            return null;
        }

        return myApplication.executeOnPooledThread(() -> {
            try {
                ImportantFolderLocker locker = StartupUtil.getLocker();

                BuiltInServer mainServer = locker instanceof ImportantFolderLockerViaBuiltInServer importantFolderLocker
                    ? importantFolderLocker.getServer()
                    : null;
                if (mainServer == null || mainServer.getEventLoopGroup() instanceof OioEventLoopGroup) {
                    server = BuiltInServer.start(1, getDefaultPort(), PORTS_COUNT, false, null);
                }
                else {
                    server = BuiltInServer.start(mainServer.getEventLoopGroup(), false, getDefaultPort(), PORTS_COUNT, true, null);
                }
                bindCustomPorts(server);
            }
            catch (Throwable e) {
                LOG.info(e);
                myNotificationService.newError(NOTIFICATION_GROUP)
                    .content(BuiltInServerLocalize.notificationContentCannotStartInternalHttpServerAndAskForRestart0(
                        myApplication.getName()
                    ))
                    .notify(null);
                return;
            }

            LOG.info("built-in server started, port " + server.getPort());

            Disposer.register(myApplication, server);
        });
    }

    @Override
    public @Nullable Disposable getServerDisposable() {
        return server;
    }

    @Override
    public boolean isOnBuiltInWebServer(@Nullable Url url) {
        return url != null && !StringUtil.isEmpty(url.getAuthority()) && isOnBuiltInWebServerByAuthority(url.getAuthority());
    }

    @Override
    public Url addAuthToken(Url url) {
        if (url.getParameters() != null) {
            // built-in server url contains query only if token specified
            return url;
        }
        return Urls.newUrl(
            url.getScheme(),
            url.getAuthority(),
            url.getPath(),
            "?" + BuiltInWebServerKt.TOKEN_PARAM_NAME + "=" + acquireToken()
        );
    }

    @Override
    public void configureRequestToWebServer(URLConnection connection) {
        connection.setRequestProperty(BuiltInWebServerKt.TOKEN_HEADER_NAME, acquireToken());
    }

    @Override
    public boolean isRequestSigned(HttpRequest request) {
        return myApplication.getInstance(BuiltInWebServerAuth.class).isRequestSigned(request);
    }

    private String acquireToken() {
        return myApplication.getInstance(BuiltInWebServerAuth.class).acquireToken();
    }

    @Override
    public boolean isLocalHost(String host, boolean onlyAnyOrLoopback, boolean hostsOnly) {
        if (NetUtil.isLocalhost(host)) {
            return true;
        }

        // if IP address, it is safe to use getByName (not affected by DNS rebinding)
        if (onlyAnyOrLoopback && !InetAddresses.isInetAddress(host)) {
            return false;
        }

        ThrowingFunction<InetAddress, Boolean, SocketException> isLocal = inetAddress -> inetAddress.isAnyLocalAddress()
            || inetAddress.isLoopbackAddress()
            || NetworkInterface.getByInetAddress(inetAddress) != null;

        try {
            InetAddress address = InetAddress.getByName(host);
            if (!isLocal.applyWithException(address)) {
                return false;
            }
            // be aware - on windows hosts file doesn't contain localhost
            // hosts can contain remote addresses, so, we check it
            if (hostsOnly && !InetAddresses.isInetAddress(host)) {
                InetAddress hostInetAddress = HostsFileEntriesResolver.DEFAULT.address(host, ResolvedAddressTypes.IPV4_PREFERRED);
                return hostInetAddress != null && isLocal.applyWithException(hostInetAddress);
            }
            else {
                return true;
            }
        }
        catch (IOException ignored) {
            return false;
        }
    }

    private void bindCustomPorts(BuiltInServer server) {
        if (myApplication.isUnitTestMode()) {
            return;
        }
        myApplication.getExtensionPoint(CustomPortServerManager.class)
            .forEach(
                customPortServerManager ->
                    new SubServer(customPortServerManager, server).bind(customPortServerManager.getPort())
            );
    }

    public static boolean isOnBuiltInWebServerByAuthority(String authority) {
        int portIndex = authority.indexOf(':');
        if (portIndex < 0 || portIndex == authority.length() - 1) {
            return false;
        }

        int port = StringUtil.parseInt(authority.substring(portIndex + 1), -1);
        if (port == -1) {
            return false;
        }

        BuiltInServerOptions options = BuiltInServerOptions.getInstance();
        int idePort = BuiltInServerManager.getInstance().getPort();
        if (options.getBuiltInServerPort() != port && idePort != port) {
            return false;
        }

        String host = authority.substring(0, portIndex);
        if (NetUtil.isLocalhost(host)) {
            return true;
        }

        try {
            InetAddress inetAddress = InetAddress.getByName(host);
            return inetAddress.isLoopbackAddress()
                || inetAddress.isAnyLocalAddress()
                || (options.isBuiltInServerAvailableExternally() && idePort != port && NetworkInterface.getByInetAddress(inetAddress) != null);
        }
        catch (IOException e) {
            return false;
        }
    }
}