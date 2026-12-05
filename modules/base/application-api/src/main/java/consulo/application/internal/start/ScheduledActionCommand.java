package consulo.application.internal.start;

import org.jspecify.annotations.Nullable;

/**
 * @author VISTALL
 * @since 2026-12-05
 */
record ScheduledActionCommand(StartupActionScriptManager.ActionCommand command, @Nullable String build) {
}
