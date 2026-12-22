/*
 * Copyright 2026 HushPine contributors
 * https://github.com/SysAdminDoc/HushPine
 */
package app.morphe.extension.pinedrama.popups;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Collections;

import app.morphe.extension.pinedrama.SettingsContextRule;
import app.morphe.extension.pinedrama.settings.Settings;
import app.morphe.extension.shared.settings.PausedProcess;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** The popups Block popups names itself because PineDrama queues them without a label. */
@RunWith(RobolectricTestRunner.class)
public class PopupSwitchesTest {
    @Rule public final SettingsContextRule settingsContext = new SettingsContextRule();

    @Before @After public void emptyList() {
        PausedProcess.set(false);
        Settings.POPUP_LABEL_PICKS.save("");
        Settings.POPUP_LABEL_CATALOG.save("");
    }

    /** The rating sheet shows until it's ticked, and its first try puts it on the checklist. */
    @Test public void theRatingSheetJoinsTheChecklistAndStaysAwayOnceTicked() {
        assertFalse("it was dropped before anyone ticked it", PopupSwitches.dropRatingPrompt());
        assertEquals(Collections.singletonList(PopupSwitches.RATING_PROMPT), PopupLabelCatalog.labels());

        // The checklist saves a tick as the label's key.
        Settings.POPUP_LABEL_PICKS.save(PopupLabels.key(PopupLabelCatalog.labels().get(0)));
        assertTrue("a ticked rating sheet still shows", PopupSwitches.dropRatingPrompt());
    }

    /** With HushPine paused PineDrama shows what it would without it. */
    @Test public void aPausedHushPineLeavesTheRatingSheetAlone() {
        Settings.POPUP_LABEL_PICKS.save(PopupLabels.key(PopupSwitches.RATING_PROMPT));
        PausedProcess.set(true);
        assertFalse(PopupSwitches.dropRatingPrompt());
    }
}
