// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package consulo.versionControlSystem.impl.internal.commit;

import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.platform.base.icon.PlatformIconGroup;
import consulo.ui.Component;
import consulo.ui.Hyperlink;
import consulo.ui.HyperlinkStyle;
import consulo.ui.RelativePoint2D;
import consulo.ui.TextAttribute;
import consulo.ui.TextItemRenderer;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.popup.BaseListPopupStep;
import consulo.ui.ex.popup.JBPopupFactory;
import consulo.ui.ex.popup.ListPopup;
import consulo.ui.ex.popup.PopupStep;
import consulo.ui.image.Image;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import consulo.util.lang.StringUtil;
import consulo.versionControlSystem.commit.AmendCommitHandler;
import consulo.versionControlSystem.commit.CommitToAmend;
import consulo.versionControlSystem.localize.VcsLocalize;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

public class AmendCommitModeDropDownLink {
    private static final Logger LOG = Logger.getInstance(AmendCommitModeDropDownLink.class);
    private static final int LINK_TEXT_MAX = 20;
    private static final int SUBJECT_RIGHT_MARGIN = 72;

    private final AmendCommitHandler myAmendHandler;
    private final Hyperlink myLink;
    private CommitToAmend mySelectedItem = CommitToAmend.Last.Unknown.INSTANCE;

    @RequiredUIAccess
    public AmendCommitModeDropDownLink(AmendCommitHandler amendHandler) {
        myAmendHandler = amendHandler;
        myLink = Hyperlink.create(itemToLinkText(mySelectedItem), event -> createPopup().show(RelativePoint2D.of(event)));
        myLink.addStyle(HyperlinkStyle.DROP_DOWN);
    }

    public Component getComponent() {
        return myLink;
    }

    @RequiredUIAccess
    public void update() {
        CommitToAmend commitToAmend = myAmendHandler.getCommitToAmend();
        CommitToAmend item = commitToAmend instanceof CommitToAmend.None ? CommitToAmend.Last.Unknown.INSTANCE : commitToAmend;

        mySelectedItem = item;
        myLink.setText(itemToLinkText(item));
    }

    private static String itemToString(CommitToAmend item) {
        if (item instanceof CommitToAmend.None) {
            throw new IllegalStateException("There shouldn't be a None option in the popup");
        }
        if (item instanceof CommitToAmend.Last.Unknown) {
            return VcsLocalize.dropdownLinkAmend().get();
        }
        return ((CommitToAmend.Resolved) item).getSubject();
    }

    private static String itemToText(CommitToAmend item, int maxLength) {
        return StringUtil.shortenTextWithEllipsis(itemToString(item), maxLength, 0);
    }

    private static LocalizeValue itemToLinkText(CommitToAmend item) {
        return item instanceof CommitToAmend.Last ? VcsLocalize.dropdownLinkAmend() : LocalizeValue.of(itemToText(item, LINK_TEXT_MAX));
    }

    private static String formatLastCommitSubject(CommitToAmend.Last.Known commit, int subjectMaxLength) {
        int primaryTextLength = VcsLocalize.dropdownLinkAmend().get().length();
        int secondaryMaxLength = Math.max(subjectMaxLength - primaryTextLength - 1, 10);
        return StringUtil.shortenTextWithEllipsis(commit.getSubject(), secondaryMaxLength, 0);
    }

    @RequiredUIAccess
    private ListPopup createPopup() {
        List<CommitToAmend> initialItems = List.of(CommitToAmend.Last.Unknown.INSTANCE);
        int subjectMaxLength = SUBJECT_RIGHT_MARGIN;

        MutableFlatDataModel<CommitToAmend> model = FlatDataModel.of(initialItems);
        BaseListPopupStep<CommitToAmend> step = new BaseListPopupStep<>(null, model) {
            @Override
            public boolean isSpeedSearchEnabled() {
                return true;
            }

            @Override
            public String getTextFor(CommitToAmend value) {
                return itemToString(value);
            }

            @RequiredUIAccess
            @Override
            public PopupStep onChosen(CommitToAmend selectedValue, boolean finalChoice) {
                myAmendHandler.setCommitToAmend(selectedValue);
                return FINAL_CHOICE;
            }
        };

        ListPopup popup = JBPopupFactory.getInstance().createListPopup(step, 5);
        popup.setRenderer((TextItemRenderer<CommitToAmend>) (presentation, renderItem) -> {
            CommitToAmend commit = renderItem.getValue();
            if (commit == null) {
                return;
            }
            boolean isSelected = commit.equals(mySelectedItem)
                || (commit instanceof CommitToAmend.Last && mySelectedItem instanceof CommitToAmend.Last);
            presentation.withIcon(isSelected ? PlatformIconGroup.actionsChecked() : Image.empty(Image.DEFAULT_ICON_SIZE));

            if (commit instanceof CommitToAmend.Last.Known lastKnown) {
                presentation.append(VcsLocalize.dropdownLinkAmend(), TextAttribute.REGULAR_BOLD);
                String formattedSubject = formatLastCommitSubject(lastKnown, subjectMaxLength);
                presentation.append(LocalizeValue.of(" " + formattedSubject), TextAttribute.GRAYED);
                if (!formattedSubject.equals(lastKnown.getSubject())) {
                    presentation.withTooltip(LocalizeValue.of(lastKnown.getSubject()));
                }
            }
            else {
                String fullText = itemToString(commit);
                String popupText = itemToText(commit, subjectMaxLength);
                presentation.append(LocalizeValue.of(popupText));
                if (!popupText.equals(fullText)) {
                    presentation.withTooltip(LocalizeValue.of(fullText));
                }
            }
        });

        UIAccess uiAccess = UIAccess.current();
        myAmendHandler.getAmendSpecificCommitTargets().whenCompleteAsync((targets, error) -> {
            if (error instanceof CancellationException) {
                return;
            }

            List<CommitToAmend> loaded;
            if (error != null) {
                LOG.warn("Failed to load amend commit targets", error);
                loaded = initialItems;
            }
            else {
                loaded = targets.isEmpty() ? initialItems : new ArrayList<>(targets);
            }

            if (popup.isDisposed()) {
                return;
            }
            model.replaceAll(loaded);
            popup.pack(true, true);
        }, uiAccess);

        return popup;
    }
}
