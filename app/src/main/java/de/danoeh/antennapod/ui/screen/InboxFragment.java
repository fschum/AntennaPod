package de.danoeh.antennapod.ui.screen;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ContextMenu;
import android.widget.CheckBox;
import android.widget.PopupMenu;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Pair;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.MessageEvent;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.ui.screen.feed.ItemSortDialog;
import de.danoeh.antennapod.event.FeedListUpdateEvent;
import de.danoeh.antennapod.event.FeedItemEvent;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedCounter;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.model.feed.SubscriptionsFilter;
import de.danoeh.antennapod.storage.database.NavDrawerData;
import de.danoeh.antennapod.ui.common.ItemOffsetDecoration;
import de.danoeh.antennapod.ui.screen.subscriptions.SubscriptionTagAdapter;
import de.danoeh.antennapod.ui.screen.subscriptions.TagQueueHelper;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.episodeslist.EpisodesListFragment;
import de.danoeh.antennapod.ui.episodeslist.EpisodeSectionItem;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.List;

/**
 * Like 'EpisodesFragment' except that it only shows new episodes and
 * supports swiping to mark as read.
 */
public class InboxFragment extends EpisodesListFragment {
    public static final String TAG = "NewEpisodesFragment";
    private static final String PREF_NAME = "PrefNewEpisodesFragment";
    private static final String PREF_DO_NOT_PROMPT_REMOVE_ALL_FROM_INBOX = "prefDoNotPromptRemovalAllFromInbox";
    private SharedPreferences prefs;
    private static Pair<Integer, Integer> scrollPosition = null;
    private static final String PREF_INBOX_TAG = "inbox_tag";
    private static final String PREF_INBOX_GROUP_BY_TAG = "inbox_group_by_tag";
    private static final String PREF_INBOX_COLLAPSED_TAGS = "inbox_collapsed_tags";
    private volatile boolean groupedLoad = false;
    private volatile int groupedEpisodeCount = 0;
    private RecyclerView tagsRecycler;
    private SubscriptionTagAdapter tagAdapter;
    private Disposable tagsDisposable;
    private volatile String selectedTag = FeedPreferences.TAG_ROOT;
    private volatile FeedItemFilter inboxFilter = new FeedItemFilter(FeedItemFilter.NEW);

    @NonNull
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        final View root = super.onCreateView(inflater, container, savedInstanceState);
        toolbar.inflateMenu(R.menu.inbox);
        toolbar.setTitle(R.string.inbox_label);
        prefs = getActivity().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        selectedTag = prefs.getString(PREF_INBOX_TAG, FeedPreferences.TAG_ROOT);
        tagsRecycler = root.findViewById(R.id.tags_recycler);
        tagsRecycler.setLayoutManager(new LinearLayoutManager(getContext(), LinearLayoutManager.HORIZONTAL, false));
        tagsRecycler.addItemDecoration(new ItemOffsetDecoration(getContext(), 4, 0));
        tagAdapter = new SubscriptionTagAdapter(getActivity()) {
            @Override
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                NavDrawerData.TagItem tag = tagAdapter.getLongPressedItem();
                if (tag == null) {
                    return;
                }
                menu.add(R.string.add_new_episodes_to_queue_label).setOnMenuItemClickListener(item -> {
                    TagQueueHelper.addNewEpisodesToQueue(requireContext(), tag.getTitle());
                    return true;
                });
            }

            @Override
            protected void onTagClick(NavDrawerData.TagItem tag) {
                selectedTag = tag.getTitle();
                prefs.edit().putString(PREF_INBOX_TAG, selectedTag).apply();
                tagAdapter.setSelectedTag(selectedTag);
                page = 1;
                loadItems();
            }
        };
        tagAdapter.setSelectedTag(selectedTag);
        tagsRecycler.setAdapter(tagAdapter);
        updateToolbar();
        emptyView.setIcon(R.drawable.ic_inbox);
        emptyView.setTitle(R.string.no_inbox_head_label);
        emptyView.setMessage(R.string.home_new_empty_text);
        return root;
    }

    @Override
    protected FeedItemFilter getFilter() {
        return inboxFilter;
    }

    @Override
    protected void loadItems() {
        super.loadItems();
        loadTags();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onInboxItemsChanged(FeedItemEvent event) {
        if (groupedLoad) {
            loadItems(); // section counts changed
        } else {
            loadTags();
        }
    }

    private void loadTags() {
        if (tagsDisposable != null) {
            tagsDisposable.dispose();
        }
        tagsDisposable = Observable.fromCallable(this::loadInboxTags)
                .subscribeOn(Schedulers.computation())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(tags -> {
                    boolean hasRealTags = false;
                    for (NavDrawerData.TagItem tag : tags) {
                        if (!FeedPreferences.TAG_ROOT.equals(tag.getTitle())
                                && !FeedPreferences.TAG_UNTAGGED.equals(tag.getTitle())) {
                            hasRealTags = true;
                            break;
                        }
                    }
                    tagAdapter.setTags(tags);
                    tagAdapter.setSelectedTag(selectedTag);
                    tagsRecycler.setVisibility(hasRealTags ? View.VISIBLE : View.GONE);
                }, error -> { });
    }

    @Override
    public void onStop() {
        super.onStop();
        if (tagsDisposable != null) {
            tagsDisposable.dispose();
        }
    }

    private List<NavDrawerData.TagItem> loadInboxTags() {
        NavDrawerData data = DBReader.getNavDrawerData(new SubscriptionsFilter(""),
                UserPreferences.getFeedOrder(), FeedCounter.SHOW_NEW, Feed.STATE_SUBSCRIBED);
        NavDrawerData.TagItem all = new NavDrawerData.TagItem(FeedPreferences.TAG_ROOT);
        NavDrawerData.TagItem untagged = new NavDrawerData.TagItem(FeedPreferences.TAG_UNTAGGED);
        List<NavDrawerData.TagItem> tags = new ArrayList<>();
        for (Feed feed : data.feeds) {
            all.addFeed(feed, counter(data, feed));
        }
        for (NavDrawerData.TagItem tag : data.tags) {
            if (FeedPreferences.TAG_ROOT.equals(tag.getTitle())) {
                continue;
            }
            NavDrawerData.TagItem item = FeedPreferences.TAG_UNTAGGED.equals(tag.getTitle())
                    ? untagged : new NavDrawerData.TagItem(tag.getTitle());
            for (Feed feed : tag.getFeeds()) {
                item.addFeed(feed, counter(data, feed));
            }
            if (item != untagged && (item.getCounter() > 0 || item.getTitle().equals(selectedTag))) {
                tags.add(item);
            }
        }
        tags.add(0, all);
        if (untagged.getCounter() > 0 || FeedPreferences.TAG_UNTAGGED.equals(selectedTag)) {
            tags.add(untagged);
        }
        return tags;
    }

    private static int counter(NavDrawerData data, Feed feed) {
        Integer count = data.feedCounters.get(feed.getId());
        return count == null ? 0 : count;
    }

    private FeedItemFilter updateInboxFilter() {
        FeedItemFilter filter = TagQueueHelper.newEpisodesFilter(selectedTag);
        inboxFilter = filter;
        return filter;
    }

    @Override
    protected String getFragmentTag() {
        return TAG;
    }

    @Override
    public void onPause() {
        super.onPause();
        scrollPosition = recyclerView.getScrollPosition();
    }

    @Override
    protected void onItemsFirstLoaded() {
        recyclerView.restoreScrollPosition(scrollPosition);
    }

    @Override
    public boolean onMenuItemClick(MenuItem item) {
        if (super.onMenuItemClick(item)) {
            return true;
        }
        if (item.getItemId() == R.id.remove_all_inbox_item) {
            if (prefs.getBoolean(PREF_DO_NOT_PROMPT_REMOVE_ALL_FROM_INBOX, false)) {
                removeAllFromInbox();
            } else {
                showRemoveAllDialog();
            }
            return true;
        } else if (item.getItemId() == R.id.inbox_group_by_tag) {
            prefs.edit().putBoolean(PREF_INBOX_GROUP_BY_TAG, !prefs.getBoolean(PREF_INBOX_GROUP_BY_TAG, true)).apply();
            updateToolbar();
            page = 1;
            loadItems();
            return true;
        } else if (item.getItemId() == R.id.inbox_add_to_queue) {
            TagQueueHelper.addNewEpisodesToQueue(requireContext(), selectedTag);
            return true;
        } else if (item.getItemId() == R.id.inbox_sort) {
            new InboxSortDialog().show(getChildFragmentManager(), "SortDialog");
            return true;
        }
        return false;
    }

    @NonNull
    @Override
    protected List<FeedItem> loadData() {
        groupedLoad = isGrouped();
        if (groupedLoad) {
            return loadGroupedData();
        }
        return DBReader.getEpisodes(0, page * EPISODES_PER_PAGE,
                updateInboxFilter(), UserPreferences.getInboxSortedOrder());
    }

    @NonNull
    @Override
    protected List<FeedItem> loadMoreData(int page) {
        if (groupedLoad) {
            return new ArrayList<>();
        }
        return DBReader.getEpisodes((page - 1) * EPISODES_PER_PAGE, EPISODES_PER_PAGE,
                inboxFilter, UserPreferences.getInboxSortedOrder());
    }

    @Override
    protected int loadTotalItemCount() {
        if (groupedLoad) {
            return groupedEpisodeCount;
        }
        return DBReader.getTotalEpisodeCount(inboxFilter);
    }

    private boolean isGrouped() {
        return prefs.getBoolean(PREF_INBOX_GROUP_BY_TAG, true) && FeedPreferences.TAG_ROOT.equals(selectedTag);
    }

    /**
     * All new episodes, grouped below one collapsible header per tag. An episode is listed
     * under the alphabetically first tag of its podcast, so it appears only once.
     */
    private List<FeedItem> loadGroupedData() {
        updateInboxFilter();
        List<FeedItem> all = DBReader.getEpisodes(0, Integer.MAX_VALUE,
                inboxFilter, UserPreferences.getInboxSortedOrder());
        Map<Long, String> feedTag = new HashMap<>();
        for (Feed feed : DBReader.getFeedList()) {
            List<String> tags = new ArrayList<>(feed.getPreferences().getTags());
            tags.remove(FeedPreferences.TAG_ROOT);
            Collections.sort(tags, String.CASE_INSENSITIVE_ORDER);
            feedTag.put(feed.getId(), tags.isEmpty() ? FeedPreferences.TAG_UNTAGGED : tags.get(0));
        }
        Map<String, List<FeedItem>> groups = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        List<FeedItem> untagged = new ArrayList<>();
        for (FeedItem item : all) {
            String tag = feedTag.get(item.getFeedId());
            if (tag == null || FeedPreferences.TAG_UNTAGGED.equals(tag)) {
                untagged.add(item);
            } else {
                if (!groups.containsKey(tag)) {
                    groups.put(tag, new ArrayList<>());
                }
                groups.get(tag).add(item);
            }
        }
        if (groups.isEmpty()) {
            groupedEpisodeCount = all.size();
            return all;
        }
        if (!untagged.isEmpty()) {
            groups.put(FeedPreferences.TAG_UNTAGGED, untagged);
        }
        Set<String> collapsed = prefs.getStringSet(PREF_INBOX_COLLAPSED_TAGS, Collections.emptySet());
        List<FeedItem> result = new ArrayList<>();
        int visible = 0;
        long sectionId = -1;
        for (Map.Entry<String, List<FeedItem>> group : groups.entrySet()) {
            if (FeedPreferences.TAG_UNTAGGED.equals(group.getKey())) {
                continue; // added last
            }
            boolean isCollapsed = collapsed.contains(group.getKey());
            result.add(new EpisodeSectionItem(sectionId--, group.getKey(), group.getValue().size(), isCollapsed));
            if (!isCollapsed) {
                result.addAll(group.getValue());
                visible += group.getValue().size();
            }
        }
        if (!untagged.isEmpty()) {
            boolean isCollapsed = collapsed.contains(FeedPreferences.TAG_UNTAGGED);
            result.add(new EpisodeSectionItem(sectionId, FeedPreferences.TAG_UNTAGGED, untagged.size(), isCollapsed));
            if (!isCollapsed) {
                result.addAll(untagged);
                visible += untagged.size();
            }
        }
        groupedEpisodeCount = visible;
        return result;
    }

    @Override
    protected void onSectionClick(EpisodeSectionItem section) {
        Set<String> collapsed = new HashSet<>(
                prefs.getStringSet(PREF_INBOX_COLLAPSED_TAGS, Collections.emptySet()));
        if (!collapsed.remove(section.getTag())) {
            collapsed.add(section.getTag());
        }
        prefs.edit().putStringSet(PREF_INBOX_COLLAPSED_TAGS, collapsed).apply();
        loadItems();
    }

    @Override
    protected void onSectionLongClick(EpisodeSectionItem section, View anchor) {
        PopupMenu popup = new PopupMenu(requireContext(), anchor);
        popup.getMenu().add(R.string.add_new_episodes_to_queue_label).setOnMenuItemClickListener(item -> {
            TagQueueHelper.addNewEpisodesToQueue(requireContext(), section.getTag());
            return true;
        });
        popup.show();
    }

    @Override
    protected void updateToolbar() {
        super.updateToolbar();
        MenuItem groupItem = toolbar.getMenu().findItem(R.id.inbox_group_by_tag);
        if (groupItem != null && prefs != null) {
            groupItem.setChecked(prefs.getBoolean(PREF_INBOX_GROUP_BY_TAG, true));
        }
    }

    private void removeAllFromInbox() {
        long[] feedIds = inboxFilter.getFeedIds();
        if (feedIds == null) {
            DBWriter.removeAllNewFlags();
        } else {
            for (long feedId : feedIds) {
                DBWriter.removeFeedNewFlag(feedId);
            }
        }
        EventBus.getDefault().post(new MessageEvent(getString(R.string.removed_all_inbox_msg)));
    }

    private void showRemoveAllDialog() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(getContext());
        builder.setTitle(R.string.remove_all_inbox_label);
        if (FeedPreferences.TAG_ROOT.equals(selectedTag)) {
            builder.setMessage(R.string.remove_all_inbox_confirmation_msg);
        } else {
            builder.setMessage(getString(R.string.remove_tag_inbox_confirmation_msg,
                    FeedPreferences.TAG_UNTAGGED.equals(selectedTag) ? getString(R.string.tag_untagged) : selectedTag));
        }

        View view = View.inflate(getContext(), R.layout.checkbox_do_not_show_again, null);
        CheckBox checkNeverAskAgain = view.findViewById(R.id.checkbox_do_not_show_again);
        builder.setView(view);

        builder.setPositiveButton(R.string.confirm_label, (dialog, which) -> {
            dialog.dismiss();
            removeAllFromInbox();
            prefs.edit().putBoolean(PREF_DO_NOT_PROMPT_REMOVE_ALL_FROM_INBOX, checkNeverAskAgain.isChecked()).apply();
        });
        builder.setNegativeButton(R.string.cancel_label, null);
        builder.show();
    }

    public static class InboxSortDialog extends ItemSortDialog {
        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            sortOrder = UserPreferences.getInboxSortedOrder();
        }

        @Override
        protected void onAddItem(int title, SortOrder ascending, SortOrder descending, boolean ascendingIsDefault) {
            if (ascending == SortOrder.DATE_OLD_NEW || ascending == SortOrder.DURATION_SHORT_LONG) {
                super.onAddItem(title, ascending, descending, ascendingIsDefault);
            }
        }

        @Override
        protected void onSelectionChanged() {
            super.onSelectionChanged();
            UserPreferences.setInboxSortedOrder(sortOrder);
            EventBus.getDefault().post(new FeedListUpdateEvent(0));
        }
    }
}
