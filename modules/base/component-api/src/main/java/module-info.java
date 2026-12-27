import org.jspecify.annotations.NullMarked;

/**
 * @author VISTALL
 * @since 2022-01-16
 */
@NullMarked
@SuppressWarnings("module")
module consulo.component.api {
    requires transitive consulo.disposer.api;
    requires transitive consulo.logging.api;
    requires transitive consulo.util.dataholder;
    requires transitive consulo.util.lang;
    requires transitive consulo.util.collection.primitive;
    requires transitive consulo.util.io;
    requires transitive consulo.container.api;
    requires transitive consulo.annotation;
    requires transitive consulo.ui.api;
    requires transitive consulo.localize.api;
    requires transitive consulo.util.xml.serializer;
    requires transitive consulo.util.concurrent;
    requires transitive consulo.util.concurrent.coroutine;
    requires transitive consulo.util.collection;
    requires transitive consulo.platform.api;
    requires transitive consulo.util.jdom;
    requires transitive org.jdom;
    requires transitive org.slf4j;
    requires transitive jakarta.inject;
    requires transitive com.dslplatform.json;

    requires static consulo.hacking.java.base;
    requires static com.ibm.icu;

    exports consulo.component;
    exports consulo.component.bind;
    exports consulo.component.extension;
    exports consulo.component.extension.preview;
    exports consulo.component.persist;
    exports consulo.component.persist.scheme;
    exports consulo.component.macro;
    exports consulo.component.messagebus;
    exports consulo.component.util;
    exports consulo.component.util.localize;
    exports consulo.component.util.pointer;
    exports consulo.component.util.text;
    exports consulo.component.util.graph;
    exports consulo.component.util.config;

    exports consulo.component.internal to
        consulo.application.api,
        consulo.application.impl,
        consulo.color.scheme.impl,
        consulo.component.impl,
        consulo.component.store.api,
        consulo.component.store.impl,
        consulo.datacontext.api,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.external.service.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.code.style.api,
        consulo.language.code.style.impl,
        consulo.language.editor.impl,
        consulo.module.impl,
        consulo.project.impl,
        consulo.test.impl,
        consulo.ui.ex.impl,
        consulo.virtual.file.system.api,
        consulo.web.editor.impl,
        consulo.lsp.ui.impl,
        consulo.headless.ui.impl,
        consulo.lsp.ide.impl,
        consulo.web.ide,
        consulo.web.ui.impl;

    exports consulo.component.internal.inject to
        consulo.application.impl,
        consulo.component.impl,
        consulo.desktop.awt.editor.impl,
        consulo.desktop.awt.ide.impl,
        consulo.desktop.awt.ui.impl,
        consulo.desktop.qt.editor.impl,
        consulo.desktop.qt.ide.impl,
        consulo.desktop.qt.ui.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.editor.api,
        consulo.module.impl,
        consulo.project.impl,
        consulo.test.impl,
        consulo.ui.ex.impl;

    uses consulo.component.bind.InjectingBinding;
    uses consulo.component.bind.TopicBinding;
    uses consulo.component.internal.inject.RootInjectingContainerFactory;
}