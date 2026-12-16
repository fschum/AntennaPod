package de.danoeh.antennapod.ui.screen;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.playback.PlaybackHistoryEvent;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.ui.episodeslist.EpisodeSectionItem;
import de.danoeh.antennapod.ui.episodeslist.EpisodesListFragment;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class WhatToPlayFragment extends EpisodesListFragment {
    public static final String TAG = "WhatToPlayFragment";
    private static final String PREF_NAME = "WhatToPlay";
    private static final String PREF_COLLAPSED = "collapsed";
    private static final int NEWEST_COUNT = 10;
    private static final int RECENT_COUNT = 10;
    private static final FeedItemFilter FILTER_NEWEST = new FeedItemFilter(FeedItemFilter.UNPLAYED);
    private static final FeedItemFilter FILTER_RECENT = new FeedItemFilter(FeedItemFilter.PAUSED);
    private static final FeedItemFilter FILTER_FAVORITES = new FeedItemFilter(
            FeedItemFilter.IS_FAVORITE, FeedItemFilter.INCLUDE_ALL_FEED_STATES);
    private SharedPreferences prefs;
    private int episodeCount;

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        prefs = requireContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        final View root = super.onCreateView(inflater, container, savedInstanceState);
        toolbar.inflateMenu(R.menu.favorites);
        toolbar.setTitle(R.string.what_to_play_label);
        updateToolbar();
        emptyView.setIcon(R.drawable.ic_playlist_play);
        emptyView.setTitle(R.string.what_to_play_label);
        emptyView.setMessage(R.string.what_to_play_empty);
        return root;
    }

    @Override
    protected FeedItemFilter getFilter() {
        return FeedItemFilter.unfiltered();
    }

    @Override
    protected String getFragmentTag() {
        return TAG;
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onHistoryUpdated(PlaybackHistoryEvent event) {
        loadItems();
    }

    @NonNull
    @Override
    protected List<FeedItem> loadData() {
        Set<String> collapsed = prefs.getStringSet(PREF_COLLAPSED, Collections.emptySet());
        Set<Long> shown = new HashSet<>();
        List<FeedItem> result = new ArrayList<>();
        episodeCount = 0;

        List<FeedItem> newest = DBReader.getEpisodes(0, NEWEST_COUNT, FILTER_NEWEST, SortOrder.DATE_NEW_OLD);
        addSection(result, -1, getString(R.string.what_to_play_newest), newest, collapsed, shown);

        List<FeedItem> recent = DBReader.getEpisodes(0, Integer.MAX_VALUE, FILTER_RECENT, SortOrder.DATE_NEW_OLD);
        Collections.sort(recent, (a, b) -> Long.compare(lastPlayed(b), lastPlayed(a)));
        if (recent.size() > RECENT_COUNT) {
            recent = new ArrayList<>(recent.subList(0, RECENT_COUNT));
        }
        addSection(result, -2, getString(R.string.what_to_play_recent), recent, collapsed, shown);

        List<FeedItem> favorites = DBReader.getEpisodes(0, Integer.MAX_VALUE, FILTER_FAVORITES,
                SortOrder.DATE_NEW_OLD);
        addSection(result, -3, getString(R.string.favorite_episodes_label), favorites, collapsed, shown);
        return result;
    }

    private static long lastPlayed(FeedItem item) {
        return item.getMedia() != null ? item.getMedia().getLastPlayedTimeStatistics() : 0;
    }

    private void addSection(List<FeedItem> result, long id, String title, List<FeedItem> items,
                            Set<String> collapsed, Set<Long> shown) {
        List<FeedItem> unique = new ArrayList<>();
        for (FeedItem item : items) {
            if (shown.add(item.getId())) {
                unique.add(item);
            }
        }
        if (unique.isEmpty()) {
            return;
        }
        boolean isCollapsed = collapsed.contains(title);
        result.add(new EpisodeSectionItem(id, title, unique.size(), isCollapsed));
        if (!isCollapsed) {
            result.addAll(unique);
            episodeCount += unique.size();
        }
    }

    @Override
    protected void onSectionClick(EpisodeSectionItem section) {
        Set<String> collapsed = new HashSet<>(prefs.getStringSet(PREF_COLLAPSED, Collections.emptySet()));
        if (!collapsed.remove(section.getTag())) {
            collapsed.add(section.getTag());
        }
        prefs.edit().putStringSet(PREF_COLLAPSED, collapsed).apply();
        loadItems();
    }

    @NonNull
    @Override
    protected List<FeedItem> loadMoreData(int page) {
        return new ArrayList<>();
    }

    @Override
    protected int loadTotalItemCount() {
        return episodeCount;
    }
}
