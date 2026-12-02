/**
 * @author VISTALL
 * @since 2022-09-02
 */
@SuppressWarnings("module")
module consulo.external.system.api {
    requires transitive consulo.project.api;
    requires transitive consulo.configurable.api;
    requires transitive consulo.file.chooser.api;
    requires transitive consulo.process.api;
    requires transitive consulo.module.api;
    requires transitive consulo.module.content.api;
    requires transitive consulo.module.creation.api;
    requires transitive consulo.execution.api;
    requires transitive consulo.execution.debug.api;
    requires transitive consulo.build.ui.api;

    requires transitive consulo.external.system.rt;

    requires consulo.util.rmi;
    requires consulo.util.nodep;

    exports consulo.externalSystem;
    exports consulo.externalSystem.autoimport;
    exports consulo.externalSystem.autoimport.changes;
    exports consulo.externalSystem.autoimport.settings;
    exports consulo.externalSystem.autolink;
    exports consulo.externalSystem.importing;
    exports consulo.externalSystem.execution;
    exports consulo.externalSystem.model;
    exports consulo.externalSystem.model.execution;
    exports consulo.externalSystem.model.setting;
    exports consulo.externalSystem.model.task;
    exports consulo.externalSystem.service.execution;
    exports consulo.externalSystem.service.notification;
    exports consulo.externalSystem.service.setting;
    exports consulo.externalSystem.service.project;
    exports consulo.externalSystem.service.project.manage;
    exports consulo.externalSystem.service.project.autoimport;
    exports consulo.externalSystem.service;
    exports consulo.externalSystem.setting;
    exports consulo.externalSystem.task;
    exports consulo.externalSystem.issue;
    exports consulo.externalSystem.model.project;
    exports consulo.externalSystem.service.module.extension;
    exports consulo.externalSystem.scope;
    exports consulo.externalSystem.ui;
    exports consulo.externalSystem.util;
    exports consulo.externalSystem.localize;
    exports consulo.externalSystem.view;

    // TODO remove this dependency in future
    requires java.desktop;
    // TODO remove this dependency in future
    exports consulo.externalSystem.ui.awt;

    exports consulo.externalSystem.internal to
        consulo.external.system.impl,
        consulo.ide.impl;
    exports consulo.externalSystem.internal.ui to
        consulo.external.system.impl,
        consulo.ide.impl;

    opens consulo.externalSystem.model.execution to consulo.util.xml.serializer;
    opens consulo.externalSystem.service.execution to consulo.util.xml.serializer, consulo.execution.api;
    opens consulo.externalSystem.setting to consulo.util.xml.serializer;
}