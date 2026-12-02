/**
 * @author VISTALL
 * @since 2022-02-16
 */
@SuppressWarnings("module")
module consulo.language.impl {
    requires consulo.document.impl;
    requires transitive consulo.language.api;
    requires consulo.module.api;
    requires consulo.module.content.api;
    requires transitive consulo.project.api;
    requires consulo.undo.redo.api;
    requires consulo.util.interner;
    requires consulo.application.impl;
    requires consulo.virtual.file.system.impl;

    exports consulo.language.impl;
    exports consulo.language.impl.ast;
    exports consulo.language.impl.file;
    exports consulo.language.impl.parser;
    exports consulo.language.impl.psi;
    exports consulo.language.impl.psi.path;
    exports consulo.language.impl.psi.pointer;
    exports consulo.language.impl.psi.stub;
    exports consulo.language.impl.psi.template;
    exports consulo.language.impl.util;

    // internal implementation
    exports consulo.language.impl.plain to
        consulo.ide.impl,
        consulo.test.impl;
    exports consulo.language.impl.internal.ast to
        consulo.ide.impl,
        consulo.language.code.style.api,
        consulo.test.impl;
    exports consulo.language.impl.internal.file to
        consulo.ide.impl,
        consulo.language.code.style.impl,
        consulo.language.index.impl,
        consulo.language.inject.impl;

    exports consulo.language.impl.internal.parser to
        consulo.ide.impl,
        consulo.test.impl;
    exports consulo.language.impl.internal.psi to
        consulo.component.impl,
        consulo.file.editor.impl,
        consulo.ide.impl,
        consulo.it,
        consulo.language.code.style.api,
        consulo.language.code.style.impl,
        consulo.language.editor.impl,
        consulo.language.index.impl,
        consulo.language.inject.impl,
        consulo.project.ui.view.impl,
        consulo.test.impl,
        consulo.util.xml.serializer;

    exports consulo.language.impl.internal.psi.diff to
        consulo.ide.impl,
        consulo.language.inject.impl,
        consulo.language.editor.impl;

    exports consulo.language.impl.internal.psi.pointer to
        consulo.ide.impl,
        consulo.language.inject.impl,
        consulo.test.impl;
    exports consulo.language.impl.internal.psi.stub to
        consulo.ide.impl,
        consulo.language.editor.impl,
        consulo.language.index.impl;
    exports consulo.language.impl.internal.pom to
        consulo.ide.impl,
        consulo.language.code.style.impl;
    exports consulo.language.impl.internal.template to consulo.ide.impl;
    exports consulo.language.impl.internal.psi.search to
        consulo.ide.impl,
        consulo.it,
        consulo.test.impl;
    exports consulo.language.impl.internal.content.scope to
        consulo.ide.impl,
        consulo.language.index.impl;
    exports consulo.language.impl.internal.fileType to
        consulo.ide.impl;
}