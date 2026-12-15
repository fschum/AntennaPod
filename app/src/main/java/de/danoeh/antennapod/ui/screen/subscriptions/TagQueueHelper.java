package de.danoeh.antennapod.ui.screen.subscriptions;

import android.content.Context;
import android.util.Log;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.event.MessageEvent;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import org.greenrobot.eventbus.EventBus;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class TagQueueHelper {
    private static final String TAG = "TagQueueHelper";

    private TagQueueHelper() {
    }

    public static long[] feedIdsForTag(String tag) {
        if (FeedPreferences.TAG_ROOT.equals(tag)) {
            return null;
        }
        List<Long> ids = new ArrayList<>();
        for (Feed feed : DBReader.getFeedList()) {
            if (feed.getState() != Feed.STATE_SUBSCRIBED) {
                continue;
            }
            Set<String> tags = feed.getPreferences().getTags();
            boolean untagged = tags.isEmpty() || (tags.size() == 1 && tags.contains(FeedPreferences.TAG_ROOT));
            if (FeedPreferences.TAG_UNTAGGED.equals(tag) ? untagged : tags.contains(tag)) {
                ids.add(feed.getId());
            }
        }
        long[] feedIds = new long[ids.size()];
        for (int i = 0; i < feedIds.length; i++) {
            feedIds[i] = ids.get(i);
        }
        return feedIds;
    }

    public static FeedItemFilter newEpisodesFilter(String tag) {
        return newEpisodesFilter(tag, FeedItemFilter.NEW);
    }

    private static FeedItemFilter newEpisodesFilter(String tag, String... properties) {
        FeedItemFilter filter = new FeedItemFilter(properties);
        long[] feedIds = feedIdsForTag(tag);
        return feedIds == null ? filter : new FeedItemFilter(filter, feedIds);
    }

    public static void addNewEpisodesToQueue(Context context, String tag) {
        Context appContext = context.getApplicationContext();
        Completable.fromAction(() -> {
            List<FeedItem> items = DBReader.getEpisodes(0, Integer.MAX_VALUE,
                    newEpisodesFilter(tag, FeedItemFilter.NEW, FeedItemFilter.NOT_QUEUED),
                    UserPreferences.getInboxSortedOrder());
            List<FeedItem> withMedia = new ArrayList<>();
            for (FeedItem item : items) {
                if (item.hasMedia()) {
                    withMedia.add(item);
                }
            }
            DBWriter.addQueueItem(appContext, withMedia.toArray(new FeedItem[0])).get();
            EventBus.getDefault().post(new MessageEvent(appContext.getResources()
                    .getQuantityString(R.plurals.added_to_queue_message, withMedia.size(), withMedia.size())));
        }).subscribeOn(Schedulers.io())
                .subscribe(() -> { }, error -> Log.e(TAG, Log.getStackTraceString(error)));
    }
}
