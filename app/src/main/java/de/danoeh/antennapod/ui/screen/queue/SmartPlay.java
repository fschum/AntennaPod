package de.danoeh.antennapod.ui.screen.queue;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;

public class SmartPlay {
    private static final String TAG = "SmartPlay";
    private static final String PREF_NAME = "SmartPlays";
    private static final String PREF_LIST = "list";
    private static final String PREF_ACTIVE = "active";
    public static final int ORDER_NEWEST = 0;
    public static final int ORDER_OLDEST = 1;
    public static final int ORDER_RANDOM = 2;
    public static final int[] COUNTS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 50};

    public String name;
    public final List<Rule> rules = new ArrayList<>();

    public static class Rule {
        public int order = ORDER_NEWEST;
        public int count = 1;
        public long feedId = 0;
        public String tag = null;

        Rule copy() {
            Rule rule = new Rule();
            rule.order = order;
            rule.count = count;
            rule.feedId = feedId;
            rule.tag = tag;
            return rule;
        }
    }

    public SmartPlay(String name) {
        this.name = name;
    }

    public SmartPlay copy() {
        SmartPlay smartPlay = new SmartPlay(name);
        for (Rule rule : rules) {
            smartPlay.rules.add(rule.copy());
        }
        return smartPlay;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static List<SmartPlay> loadAll(Context context) {
        List<SmartPlay> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs(context).getString(PREF_LIST, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject json = array.getJSONObject(i);
                SmartPlay smartPlay = new SmartPlay(json.getString("name"));
                JSONArray rules = json.getJSONArray("rules");
                for (int j = 0; j < rules.length(); j++) {
                    JSONObject r = rules.getJSONObject(j);
                    Rule rule = new Rule();
                    rule.order = r.optInt("order", ORDER_NEWEST);
                    rule.count = r.optInt("count", 1);
                    rule.feedId = r.optLong("feedId", 0);
                    rule.tag = r.has("tag") ? r.getString("tag") : null;
                    smartPlay.rules.add(rule);
                }
                result.add(smartPlay);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Could not read SmartPlays", e);
        }
        return result;
    }

    public static void saveAll(Context context, List<SmartPlay> smartPlays) {
        JSONArray array = new JSONArray();
        try {
            for (SmartPlay smartPlay : smartPlays) {
                JSONObject json = new JSONObject();
                json.put("name", smartPlay.name);
                JSONArray rules = new JSONArray();
                for (Rule rule : smartPlay.rules) {
                    JSONObject r = new JSONObject();
                    r.put("order", rule.order);
                    r.put("count", rule.count);
                    r.put("feedId", rule.feedId);
                    if (rule.tag != null) {
                        r.put("tag", rule.tag);
                    }
                    rules.put(r);
                }
                json.put("rules", rules);
                array.put(json);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Could not write SmartPlays", e);
            return;
        }
        prefs(context).edit().putString(PREF_LIST, array.toString()).apply();
    }

    public static String getActiveName(Context context) {
        return prefs(context).getString(PREF_ACTIVE, null);
    }

    public static void setActiveName(Context context, String name) {
        prefs(context).edit().putString(PREF_ACTIVE, name).apply();
    }

    public List<FeedItem> buildPlaylist() {
        List<FeedItem> result = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        long mediaId = PlaybackPreferences.getCurrentlyPlayingFeedMediaId();
        if (mediaId != PlaybackPreferences.NO_MEDIA_PLAYING) {
            FeedMedia media = DBReader.getFeedMedia(mediaId);
            FeedItem current = media != null ? DBReader.getFeedItem(media.getItemId()) : null;
            if (current != null && !current.isPlayed()) {
                result.add(current);
                ids.add(current.getId());
            }
        }
        List<Feed> feeds = DBReader.getFeedList();
        for (Rule rule : rules) {
            List<Long> feedIds = new ArrayList<>();
            for (Feed feed : feeds) {
                if (rule.tag != null ? feed.getPreferences().getTags().contains(rule.tag)
                        : feed.getId() == rule.feedId) {
                    feedIds.add(feed.getId());
                }
            }
            if (feedIds.isEmpty()) {
                continue;
            }
            long[] idArray = new long[feedIds.size()];
            for (int i = 0; i < idArray.length; i++) {
                idArray[i] = feedIds.get(i);
            }
            FeedItemFilter filter = new FeedItemFilter(
                    new FeedItemFilter(FeedItemFilter.UNPLAYED, FeedItemFilter.HAS_MEDIA), idArray);
            List<FeedItem> items = DBReader.getEpisodes(0, Integer.MAX_VALUE, filter,
                    rule.order == ORDER_OLDEST ? SortOrder.DATE_OLD_NEW : SortOrder.DATE_NEW_OLD);
            if (rule.order == ORDER_RANDOM) {
                Collections.shuffle(items);
            }
            int added = 0;
            for (FeedItem item : items) {
                if (added >= rule.count) {
                    break;
                }
                if (ids.add(item.getId())) {
                    result.add(item);
                    added++;
                }
            }
        }
        return result;
    }
}
