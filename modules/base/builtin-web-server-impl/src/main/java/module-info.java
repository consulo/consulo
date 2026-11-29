/**
 * @author VISTALL
 * @since 2022-09-16
 */
@SuppressWarnings("module")
module consulo.builtin.web.server.impl {
    requires consulo.application.impl;
    requires consulo.builtin.web.server.api;
    requires consulo.project.ui.api;
    requires consulo.external.service.api;
    requires consulo.util.netty;
    requires com.google.common;
    requires consulo.execution.debug.api;
    requires consulo.language.api;
    requires consulo.web.browser.api;
    requires consulo.virtual.file.system.http.api;
    requires consulo.code.editor.api;
    requires consulo.document.api;

    requires xmlrpc.client;
    requires xmlrpc.common;
    requires xmlrpc.server;

    requires io.netty.buffer;
    requires io.netty.codec;
    requires io.netty.codec.http;
    requires io.netty.common;
    requires io.netty.handler;
    requires io.netty.resolver;
    requires io.netty.transport;

    exports consulo.builtinWebServer.impl to consulo.ide.impl;
    exports consulo.builtinWebServer.impl.http to consulo.desktop.ide.impl;
    exports consulo.builtinWebServer.impl.webServer to consulo.lsp.ide.impl, consulo.web.ide;
    exports consulo.builtinWebServer.impl.webServer.liveReload to consulo.lsp.ide.impl, consulo.web.ide;

    opens consulo.builtinWebServer.impl.json to com.google.gson;
    opens consulo.builtinWebServer.impl to consulo.util.xml.serializer;
}