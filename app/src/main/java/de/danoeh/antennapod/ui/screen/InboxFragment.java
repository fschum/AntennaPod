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
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.episodeslist.EpisodesListFragment;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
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
        loadTags();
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
        FeedItemFilter filter = new FeedItemFilter(FeedItemFilter.NEW);
        String tag = selectedTag;
        if (!FeedPreferences.TAG_ROOT.equals(tag)) {
            List<Long> ids = new ArrayList<>();
            for (Feed feed : DBReader.getFeedList()) {
                if (feed.getState() != Feed.STATE_SUBSCRIBED) {
                    continue;
                }
                boolean untagged = feed.getPreferences().getTags().isEmpty()
                        || (feed.getPreferences().getTags().size() == 1
                            && feed.getPreferences().getTags().contains(FeedPreferences.TAG_ROOT));
                if (FeedPreferences.TAG_UNTAGGED.equals(tag) ? untagged : feed.getPreferences().getTags().contains(tag)) {
                    ids.add(feed.getId());
                }
            }
            long[] feedIds = new long[ids.size()];
            for (int i = 0; i < feedIds.length; i++) {
                feedIds[i] = ids.get(i);
            }
            filter = new FeedItemFilter(filter, feedIds);
        }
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
        } else if (item.getItemId() == R.id.inbox_sort) {
            new InboxSortDialog().show(getChildFragmentManager(), "SortDialog");
            return true;
        }
        return false;
    }

    @NonNull
    @Override
    protected List<FeedItem> loadData() {
        return DBReader.getEpisodes(0, page * EPISODES_PER_PAGE,
                updateInboxFilter(), UserPreferences.getInboxSortedOrder());
    }

    @NonNull
    @Override
    protected List<FeedItem> loadMoreData(int page) {
        return DBReader.getEpisodes((page - 1) * EPISODES_PER_PAGE, EPISODES_PER_PAGE,
                inboxFilter, UserPreferences.getInboxSortedOrder());
    }

    @Override
    protected int loadTotalItemCount() {
        return DBReader.getTotalEpisodeCount(inboxFilter);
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
