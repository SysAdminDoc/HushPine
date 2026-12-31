/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.pinedrama.search;

import android.view.View;
import android.view.ViewGroup;

import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.pinedrama.settings.Settings;
import app.morphe.extension.pinedrama.settings.SettingsStatus;
import app.morphe.extension.shared.Logger;

/** Whether the search page's suggested words are asked for and shown. */
@SuppressWarnings("unused")
public final class SearchSuggestions {
    /** Each board this hid, with the height PineDrama gave it. Main thread only. */
    private static final Map<View, Integer> hiddenBoards = new WeakHashMap<>();

    private SearchSuggestions() {
    }

    /**
     * The drama search page's board ("Top genres", "Top searches", "Top hits", "Just in"), handed
     * over each time the page asks for its container. The page shows and hides that container
     * itself as you type, so this leaves its visibility alone and gives it no height instead, which
     * keeps every later show empty. Turning the switch off gives the height back.
     */
    public static ViewGroup filterBoard(ViewGroup board) {
        try {
            if (board == null) return null;
            ViewGroup.LayoutParams params = board.getLayoutParams();
            if (params == null) return board;
            Integer kept = hiddenBoards.get(board);
            if (shouldHide()) {
                if (kept == null) {
                    hiddenBoards.put(board, params.height);
                    params.height = 0;
                    board.setLayoutParams(params);
                }
            } else if (kept != null) {
                hiddenBoards.remove(board);
                params.height = kept;
                board.setLayoutParams(params);
            }
        } catch (Throwable failure) {
            Logger.printException(() -> "Could not hide the search board", failure);
        }
        return board;
    }

    public static boolean shouldHide() {
        return SettingsStatus.hideSearchSuggestionsEnabled && Settings.HIDE_SEARCH_SUGGESTIONS.get();
    }

    /**
     * Whether the search rewards service is withheld (issue #21): the points banner under the
     * search box and the coin counter over results. PineDrama's pages treat a missing service as
     * an account with no rewards.
     */
    public static boolean shouldHideRewards() {
        return SettingsStatus.hideSearchSuggestionsEnabled && Settings.HIDE_SEARCH_REWARDS.get();
    }

    /**
     * PineDrama's answer to whether a search rewards feature is downloaded, asked by each rewards
     * service's lazy getter. Answering no hands out the placeholder service, so no coin or
     * banner is built until PineDrama restarts with the switch off.
     */
    public static boolean filterRewardsLoaded(boolean loaded) {
        return loaded && !shouldHideRewards();
    }

    public static boolean filterCachedSuggestions(boolean nativeValue) {
        return nativeValue && !shouldHide();
    }

    public static Object filterLynxParameter(String key, Object nativeValue) {
        if (shouldHide()) {
            if ("show_suggest_search_words".equals(key)) return Integer.valueOf(0);
            if ("is_lynx_request_suggest".equals(key)) return Boolean.FALSE;
        }
        return nativeValue;
    }

    public static int filterReentryVisibility(int nativeValue) {
        return shouldHide() ? 0 : nativeValue;
    }
}
