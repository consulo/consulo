import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-01-16
 */
@NullMarked
@SuppressWarnings("module")
module consulo.application.api {
    // TODO [VISTALL] remove this dependency when we will ready. obsolete dep
    requires java.desktop;
    requires java.management;

    requires transitive consulo.annotation;
    requires transitive consulo.base.icon.library;
    requires transitive consulo.component.api;
    requires transitive consulo.localize.api;
    requires consulo.proxy;

    requires transitive consulo.util.concurrent.coroutine;
    requires transitive consulo.util.concurrent;
    requires transitive consulo.util.collection;
    requires transitive consulo.util.interner;

    requires transitive jakarta.inject;

    requires static consulo.util.jna;
    requires static com.sun.jna;
    requires static com.sun.jna.platform;

    requires it.unimi.dsi.fastutil;

    exports consulo.application;
    exports consulo.application.concurrent;
    exports consulo.application.concurrent.coroutine;
    exports consulo.application.dumb;
    exports consulo.application.eap;
    exports consulo.application.event;
    exports consulo.application.constraint;
    exports consulo.application.platform;
    exports consulo.application.progress;
    exports consulo.application.macro;
    exports consulo.application.presentation;
    exports consulo.application.json;
    exports consulo.application.localize;
    exports consulo.application.plugin;
    exports consulo.application.io;

    exports consulo.application.internal.start to
        consulo.ide.impl,
        consulo.external.service.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.application.internal to
        consulo.remote.server.agent.impl,
        consulo.ui.ex.impl,
        consulo.external.system.api,
        consulo.ide.impl,
        consulo.desktop.ide.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.external.system.impl,
        consulo.document.impl,
        consulo.language.api,
        consulo.language.impl,
        consulo.language.index.impl,
        consulo.application.impl,
        consulo.test.impl,
        consulo.it,
        consulo.ui.ex.api,
        consulo.project.impl,
        consulo.project.ui.impl,
        consulo.language.editor.api,
        consulo.language.editor.refactoring.api,
        consulo.language.editor.impl,
        consulo.language.code.style.impl,
        consulo.http.api,
        consulo.builtin.web.server.impl,
        consulo.mcp.server.impl,
        consulo.version.control.system.distributed.api,
        consulo.version.control.system.log.impl,
        consulo.compiler.impl,
        consulo.logging.logback.impl,
        consulo.virtual.file.system.impl,
        consulo.version.control.system.impl,
        consulo.execution.impl,
        consulo.diff.impl,
        consulo.external.service.impl,
        consulo.virtual.file.system.api,
        consulo.credential.storage.impl,
        consulo.file.editor.impl,
        consulo.desktop.awt.os.mac,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.lsp.server.impl,
        consulo.web.ide,
        consulo.web.ui.impl,
        consulo.application.content.impl,
        consulo.version.control.system.api;

    exports consulo.application.internal.query to
        consulo.application.impl,
        consulo.language.impl;

    exports consulo.application.internal.plugin to
        consulo.application.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.external.service.impl,
        consulo.ide.impl;

    exports consulo.application.internal.util to
        consulo.language.api,
        consulo.language.impl,
        consulo.language.inject.impl,
        consulo.test.impl,
        consulo.application.impl;

    exports consulo.application.internal.perfomance to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.project.impl;

    exports consulo.application.util.mac.foundation;

    exports consulo.application.internal.dateTime to
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.awt.os.mac;

    exports consulo.application.util;
    exports consulo.application.util.function;
    exports consulo.application.util.concurrent;
    exports consulo.application.util.registry;
    exports consulo.application.util.diff;
    exports consulo.application.util.query;
    exports consulo.application.util.matcher;
    exports consulo.application.util.graph;

    opens consulo.application.util.mac.foundation to com.sun.jna;
}