package de.danoeh.antennapod.playback.service.internal;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.KeyEvent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.core.util.Pair;
import androidx.media.utils.MediaConstants;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.CommandButton;
import androidx.media3.session.LibraryResult;
import androidx.media3.session.MediaLibraryService;
import androidx.media3.session.MediaSession;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.SessionError;
import androidx.media3.session.SessionResult;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.SettableFuture;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedItemFilter;
import de.danoeh.antennapod.model.feed.FeedMedia;
import de.danoeh.antennapod.model.feed.SortOrder;
import de.danoeh.antennapod.playback.base.MediaItemAdapter;
import de.danoeh.antennapod.playback.base.RewindAfterPauseUtils;
import de.danoeh.antennapod.ui.appstartintent.MediaButtonStarter;
import de.danoeh.antennapod.playback.service.R;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.DBWriter;
import de.danoeh.antennapod.storage.database.SmartPlay;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.storage.preferences.PlaybackPreferences;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.event.playback.SleepTimerUpdatedEvent;
import org.greenrobot.eventbus.EventBus;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class MediaLibrarySessionCallback implements MediaLibraryService.MediaLibrarySession.Callback {
    private static final String TAG = "M3SessionCallback";
    private static final String MEDIA_ID_ROOT = "root";
    private static final String MEDIA_ID_QUEUE = "queue";
    private static final String MEDIA_ID_DOWNLOADS = "downloads";
    private static final String MEDIA_ID_EPISODES = "episodes";
    private static final String MEDIA_ID_SUBSCRIPTIONS = "subscriptions";
    private static final String MEDIA_ID_CONTINUE_LISTENING = "continue_listening";
    private static final int CONTINUE_LISTENING_NUM_EPISODES = 8;
    private static final String MEDIA_ID_WHAT_TO_PLAY = "what_to_play";
    private static final String MEDIA_ID_SMARTPLAYS = "smartplays";
    private static final String MEDIA_ID_FEEDS = "feeds";
    private static final String MEDIA_ID_TAG_PREFIX = "tag:";
    private static final String MEDIA_ID_SMARTPLAY_PREFIX = "smartplay:";
    private static final int WHAT_TO_PLAY_NUM_EPISODES = 10;
    private static final ImmutableList<String> BROWSABLE_MEDIA_IDS = ImmutableList.of(
            MEDIA_ID_ROOT, MEDIA_ID_QUEUE, MEDIA_ID_DOWNLOADS, MEDIA_ID_EPISODES,
            MEDIA_ID_SUBSCRIPTIONS, MEDIA_ID_CONTINUE_LISTENING,
            MEDIA_ID_WHAT_TO_PLAY, MEDIA_ID_SMARTPLAYS, MEDIA_ID_FEEDS);

    protected static final SessionCommand SESSION_COMMAND_REWIND
            = new SessionCommand("rewind", Bundle.EMPTY);
    protected static final SessionCommand SESSION_COMMAND_FAST_FORWARD
            = new SessionCommand("fast_forward", Bundle.EMPTY);
    public static final SessionCommand SESSION_COMMAND_PLAYBACK_SPEED
            = new SessionCommand("playback_speed", Bundle.EMPTY);
    protected static final SessionCommand SESSION_COMMAND_NEXT_CHAPTER
            = new SessionCommand("next_chapter", Bundle.EMPTY);
    protected static final SessionCommand SESSION_COMMAND_SKIP_EPISODE
            = new SessionCommand("skip_episode", Bundle.EMPTY);
    public static final SessionCommand SESSION_COMMAND_SKIP_SILENCE
            = new SessionCommand("skip_silence", Bundle.EMPTY);
    public static final SessionCommand SESSION_COMMAND_SET_SLEEP_TIMER
            = new SessionCommand("set_sleep_timer", Bundle.EMPTY);
    public static final SessionCommand SESSION_COMMAND_DISABLE_SLEEP_TIMER
            = new SessionCommand("disable_sleep_timer", Bundle.EMPTY);
    public static final SessionCommand SESSION_COMMAND_EXTEND_SLEEP_TIMER
            = new SessionCommand("extend_sleep_timer", Bundle.EMPTY);

    private static final String EXTRA_VALUE = "value";

    public static Bundle createBundle(boolean value) {
        Bundle args = new Bundle();
        args.putBoolean(EXTRA_VALUE, value);
        return args;
    }

    public static Bundle createBundle(long value) {
        Bundle args = new Bundle();
        args.putLong(EXTRA_VALUE, value);
        return args;
    }

    public static boolean getBoolean(Bundle args, boolean defaultValue) {
        return args != null ? args.getBoolean(EXTRA_VALUE, defaultValue) : defaultValue;
    }

    public static long getLong(Bundle args, long defaultValue) {
        return args != null ? args.getLong(EXTRA_VALUE, defaultValue) : defaultValue;
    }

    private final Context context;

    public MediaLibrarySessionCallback(Context context) {
        this.context = context;
    }

    @Override
    @NonNull
    @UnstableApi
    public MediaSession.ConnectionResult onConnect(@NonNull MediaSession session,
                                                   @NonNull MediaSession.ControllerInfo controller) {
        SessionCommands sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(SESSION_COMMAND_REWIND)
                .add(SESSION_COMMAND_FAST_FORWARD)
                .add(SESSION_COMMAND_PLAYBACK_SPEED)
                .add(SESSION_COMMAND_NEXT_CHAPTER)
                .add(SESSION_COMMAND_SKIP_EPISODE)
                .add(SESSION_COMMAND_SKIP_SILENCE)
                .add(SESSION_COMMAND_SET_SLEEP_TIMER)
                .add(SESSION_COMMAND_DISABLE_SLEEP_TIMER)
                .add(SESSION_COMMAND_EXTEND_SLEEP_TIMER)
                .build();
        Player.Commands.Builder playerCommands = new Player.Commands.Builder()
                .addAllCommands();
        if (controller.getControllerVersion() != MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION
                && !context.getPackageName().equals(controller.getPackageName())) {
            playerCommands.removeAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM);
        }
        return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setMediaButtonPreferences(buildCustomLayout())
                .setAvailablePlayerCommands(playerCommands.build())
                .build();
    }

    @Override
    @UnstableApi
    public void onPostConnect(@NonNull MediaSession session, @NonNull MediaSession.ControllerInfo controller) {
        session.setMediaButtonPreferences(buildCustomLayout());
    }

    @UnstableApi
    public void refreshNotification(MediaLibraryService.MediaLibrarySession session) {
        session.setMediaButtonPreferences(buildCustomLayout());
    }

    @UnstableApi
    private ImmutableList<CommandButton> buildCustomLayout() {
        ImmutableList.Builder<CommandButton> buttons = ImmutableList.builder();

        buttons.add(new CommandButton.Builder(CommandButton.ICON_REWIND)
                .setSessionCommand(SESSION_COMMAND_REWIND)
                .setDisplayName(context.getString(R.string.rewind_label))
                .build());

        buttons.add(new CommandButton.Builder(CommandButton.ICON_FAST_FORWARD)
                .setSessionCommand(SESSION_COMMAND_FAST_FORWARD)
                .setDisplayName(context.getString(R.string.fast_forward_label))
                .build());

        if (UserPreferences.showPlaybackSpeedOnFullNotification()) {
            buttons.add(new CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(SESSION_COMMAND_PLAYBACK_SPEED)
                    .setCustomIconResId(R.drawable.ic_notification_playback_speed)
                    .setDisplayName(context.getString(R.string.playback_speed))
                    .build());
        }

        if (UserPreferences.showNextChapterOnFullNotification()) {
            buttons.add(new CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(SESSION_COMMAND_NEXT_CHAPTER)
                    .setCustomIconResId(R.drawable.ic_notification_next_chapter)
                    .setDisplayName(context.getString(R.string.next_chapter))
                    .build());
        }

        if (UserPreferences.showSkipOnFullNotification()) {
            buttons.add(new CommandButton.Builder(CommandButton.ICON_NEXT)
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .setSessionCommand(SESSION_COMMAND_SKIP_EPISODE)
                    .setDisplayName(context.getString(R.string.skip_episode_label))
                    .build());
        }

        if (UserPreferences.showSleepTimerOnFullNotification()) {
            SleepTimerUpdatedEvent sleepEvent = EventBus.getDefault().getStickyEvent(SleepTimerUpdatedEvent.class);
            boolean sleepTimerActive = sleepEvent != null && !sleepEvent.isCancelled() && !sleepEvent.isOver();
            int sleepIcon = sleepTimerActive ? R.drawable.ic_notification_sleep_off : R.drawable.ic_notification_sleep;
            SessionCommand sleepCommand = sleepTimerActive
                    ? SESSION_COMMAND_DISABLE_SLEEP_TIMER : SESSION_COMMAND_SET_SLEEP_TIMER;
            buttons.add(new CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setSessionCommand(sleepCommand)
                    .setCustomIconResId(sleepIcon)
                    .setDisplayName(context.getString(R.string.sleep_timer_label))
                    .build());
        }

        return buttons.build();
    }

    @Override
    @UnstableApi
    public boolean onMediaButtonEvent(@NonNull MediaSession session,
            @NonNull MediaSession.ControllerInfo controllerInfo, @NonNull Intent intent) {
        KeyEvent keyEvent = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (keyEvent != null && keyEvent.getAction() == KeyEvent.ACTION_DOWN
                && keyEvent.getRepeatCount() == 0) {
            boolean fromWidget = MediaButtonStarter.MEDIA_BUTTON_SOURCE_WIDGET.equals(
                    intent.getStringExtra(MediaButtonStarter.EXTRA_MEDIA_BUTTON_SOURCE));
            int keyCode = keyEvent.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                session.getPlayer().seekForward();
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_MEDIA_REWIND) {
                session.getPlayer().seekBack();
                return true;
            } else if (fromWidget && keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
                session.getPlayer().seekToNextMediaItem();
                return true;
            }
        }
        return false;
    }

    @Override
    @NonNull
    @UnstableApi
    public ListenableFuture<SessionResult> onCustomCommand(@NonNull MediaSession session,
                                                           @NonNull MediaSession.ControllerInfo controller,
                                                           @NonNull SessionCommand customCommand,
                                                           @NonNull Bundle args) {
        if (customCommand.customAction.equals(SESSION_COMMAND_REWIND.customAction)) {
            session.getPlayer().seekBack();
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        } else if (customCommand.customAction.equals(SESSION_COMMAND_FAST_FORWARD.customAction)) {
            session.getPlayer().seekForward();
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        } else if (customCommand.customAction.equals(SESSION_COMMAND_SKIP_EPISODE.customAction)) {
            session.getPlayer().seekToNextMediaItem();
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        }
        return Futures.immediateFuture(new SessionResult(SessionError.ERROR_NOT_SUPPORTED));
    }

    @Override
    @NonNull
    @UnstableApi
    public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onSetMediaItems(
            @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller,
            @NonNull List<MediaItem> mediaItems, int startIndex, long startPositionMs) {
        int index = startIndex == C.INDEX_UNSET ? 0 : startIndex;
        if (mediaItems.isEmpty()) {
            return Futures.immediateFuture(new MediaSession.MediaItemsWithStartPosition(
                    mediaItems, index, startPositionMs));
        }
        if (mediaItems.get(index).mediaId.startsWith(MEDIA_ID_SMARTPLAY_PREFIX)) {
            return playSmartPlay(mediaItems.get(index).mediaId, index, startPositionMs);
        }
        String searchQuery = mediaItems.get(index).requestMetadata.searchQuery;
        if (searchQuery != null) {
            if ("".equals(searchQuery)) {
                return playbackResumption(true); // "Play something" voice action
            }
            SettableFuture<MediaSession.MediaItemsWithStartPosition> future = SettableFuture.create();
            Maybe.fromCallable(() -> {
                List<FeedItem> results = DBReader.searchFeedItems(0, searchQuery, FeedItemFilter.unfiltered());
                for (FeedItem result : results) {
                    if (result.getMedia() != null) {
                        return result.getMedia();
                    }
                }
                return null;
            })
                    .subscribeOn(Schedulers.io())
                    .subscribe(media -> {
                        long startPosition = SkipUtils.skipIntroIfNecessary(context, media);
                        startPosition = RewindAfterPauseUtils.calculatePositionWithRewind(
                                (int) startPosition, media.getLastPlayedTimeStatistics());
                        future.set(new MediaSession.MediaItemsWithStartPosition(
                                Collections.singletonList(MediaItemAdapter.fromPlayable(context, media, false)),
                                0, startPosition));
                    }, error -> {
                        Log.e(TAG, "Voice search failed", error);
                        future.set(new MediaSession.MediaItemsWithStartPosition(
                                Collections.emptyList(), index, startPositionMs));
                    },
                        () -> future.set(new MediaSession.MediaItemsWithStartPosition(
                                Collections.emptyList(), index, startPositionMs)));
            return future;
        }
        SettableFuture<MediaSession.MediaItemsWithStartPosition> future = SettableFuture.create();
        Single.fromCallable(
                () -> {
                    List<MediaItem> updatedItems = onAddMediaItems(mediaSession, controller, mediaItems).get();
                    long mediaId = Long.parseLong(updatedItems.get(index).mediaId);
                    FeedMedia mediaDetails = DBReader.getFeedMedia(mediaId);
                    return new Pair<>(updatedItems, mediaDetails);
                })
                .subscribeOn(Schedulers.io())
                .subscribe(result -> {
                    long startPosition = startPositionMs;
                    if (startPosition == C.TIME_UNSET) {
                        startPosition = SkipUtils.skipIntroIfNecessary(context, result.second);
                        startPosition = RewindAfterPauseUtils.calculatePositionWithRewind(
                                (int) startPosition, result.second.getLastPlayedTimeStatistics());
                    }
                    future.set(new MediaSession.MediaItemsWithStartPosition(result.first, index, startPosition));
                }, error -> {
                    Log.e(TAG, "Failed to load media", error);
                    future.set(new MediaSession.MediaItemsWithStartPosition(
                            Collections.emptyList(), index, startPositionMs));
                });
        return future;
    }

    @Override
    @NonNull
    public ListenableFuture<List<MediaItem>> onAddMediaItems(@NonNull MediaSession mediaSession,
            @NonNull MediaSession.ControllerInfo controller, @NonNull List<MediaItem> mediaItems) {

        if (mediaItems.isEmpty()) {
            return Futures.immediateFuture(Collections.emptyList());
        }

        SettableFuture<List<MediaItem>> future = SettableFuture.create();
        Single.fromCallable(() -> enrichMediaItems(mediaItems))
                .subscribeOn(Schedulers.io())
                .subscribe(
                        items -> future.set(items.isEmpty() ? Collections.emptyList() : items),
                        error -> {
                            Log.e(TAG, "Failed to load media items", error);
                            future.set(Collections.emptyList());
                        }
                );
        return future;
    }

    @UnstableApi
    @Override
    @NonNull
    public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
            @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller) {
        Log.d(TAG, "onPlaybackResumption() called");
        return playbackResumption(false);
    }

    @UnstableApi
    private ListenableFuture<MediaSession.MediaItemsWithStartPosition> playbackResumption(
            boolean fallbackToRecentEpisode) {
        SettableFuture<MediaSession.MediaItemsWithStartPosition> future = SettableFuture.create();
        Maybe.fromCallable(() -> {
            FeedMedia media = DBReader.getFeedMedia(PlaybackPreferences.getCurrentlyPlayingFeedMediaId());
            if (media == null) {
                Log.d(TAG, "onPlaybackResumption: trying paused queue now");
                List<FeedItem> recentQueue = DBReader.getPausedQueue(1);
                if (!recentQueue.isEmpty()) {
                    media = recentQueue.get(0).getMedia();
                }
            }
            if (media == null && fallbackToRecentEpisode) {
                Log.d(TAG, "onPlaybackResumption: trying recent episodes now");
                List<FeedItem> items = DBReader.getEpisodes(0, 1, FeedItemFilter.unfiltered(), SortOrder.DATE_NEW_OLD);
                if (!items.isEmpty()) {
                    media = items.get(0).getMedia();
                }
            }
            return media;
        })
                .subscribeOn(Schedulers.io())
                .subscribe(
                        media -> {
                            long startPosition = SkipUtils.skipIntroIfNecessary(context, media);
                            startPosition = RewindAfterPauseUtils.calculatePositionWithRewind(
                                    (int) startPosition, media.getLastPlayedTimeStatistics());
                            Log.d(TAG, "onPlaybackResumption: resuming id=" + media.getId()
                                    + ", title=" + (media.getItem() != null ? media.getItem().getTitle() : "null")
                                    + ", startPosition=" + startPosition);
                            MediaSession.MediaItemsWithStartPosition result =
                                    new MediaSession.MediaItemsWithStartPosition(
                                            Collections.singletonList(
                                                    MediaItemAdapter.fromPlayable(context, media, false)),
                                            0, startPosition);
                            future.set(result);
                        },
                        future::setException,
                        () -> {
                            Log.d(TAG, "onPlaybackResumption: nothing to resume");
                            future.set(new MediaSession.MediaItemsWithStartPosition(
                                    Collections.emptyList(), C.INDEX_UNSET, C.TIME_UNSET));
                        }
                );
        return future;
    }

    @Override
    @NonNull
    @UnstableApi
    public ListenableFuture<LibraryResult<MediaItem>> onGetLibraryRoot(
            @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
            @Nullable MediaLibraryService.LibraryParams params) {
        Bundle rootExtras = new Bundle();
        rootExtras.putBoolean(MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED, true);
        rootExtras.putBoolean(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, true);
        final MediaLibraryService.LibraryParams libraryParams = new MediaLibraryService.LibraryParams.Builder()
                .setExtras(rootExtras).build();
        if ("com.google.android.googlequicksearchbox".equals(browser.getPackageName())) {
            // Android Auto "for you" screen
            return Futures.immediateFuture(LibraryResult.ofItem(
                    createBrowsableMediaItem(MEDIA_ID_CONTINUE_LISTENING), libraryParams));
        }
        return Futures.immediateFuture(LibraryResult.ofItem(createBrowsableMediaItem(MEDIA_ID_ROOT), libraryParams));
    }

    @Override
    @NonNull
    public ListenableFuture<LibraryResult<MediaItem>> onGetItem(
            @NonNull MediaLibraryService.MediaLibrarySession session,
            @NonNull MediaSession.ControllerInfo browser, @NonNull String mediaId) {
        if (BROWSABLE_MEDIA_IDS.contains(mediaId) || mediaId.startsWith(MediaItemAdapter.MEDIA_ID_FEED_PREFIX)
                || mediaId.startsWith(MEDIA_ID_TAG_PREFIX)) {
            SettableFuture<LibraryResult<MediaItem>> future = SettableFuture.create();
            Single.fromCallable(() -> createBrowsableMediaItem(mediaId))
                    .subscribeOn(Schedulers.io())
                    .subscribe(item -> future.set(LibraryResult.ofItem(item, null)),
                            future::setException);
            return future;
        }
        return MediaLibraryService.MediaLibrarySession.Callback.super.onGetItem(session, browser, mediaId);
    }

    @Override
    @NonNull
    public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetChildren(
            @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
            @NonNull String parentId, int page, int pageSizeRequest,
            @Nullable MediaLibraryService.LibraryParams params) {
        final int pageSize = Math.min(100, pageSizeRequest); // Safety limit when calling application wants too much
        SettableFuture<LibraryResult<ImmutableList<MediaItem>>> future = SettableFuture.create();

        if (parentId.startsWith(MEDIA_ID_TAG_PREFIX)) {
            String tag = parentId.substring(MEDIA_ID_TAG_PREFIX.length());
            Single.fromCallable(() -> {
                ImmutableList.Builder<MediaItem> builder = new ImmutableList.Builder<>();
                for (Feed feed : sortedSubscribedFeeds()) {
                    if (feed.getPreferences().getTags().contains(tag)) {
                        builder.add(MediaItemAdapter.fromFeed(context, feed));
                    }
                }
                return builder.build();
            })
                    .subscribeOn(Schedulers.io())
                    .subscribe(items -> future.set(LibraryResult.ofItemList(items, params)),
                            future::setException);
            return future;
        }
        switch (parentId) {
            case MEDIA_ID_ROOT:
                Single.fromCallable(() -> ImmutableList.of(
                                createBrowsableMediaItem(MEDIA_ID_WHAT_TO_PLAY),
                                createBrowsableMediaItem(MEDIA_ID_QUEUE),
                                createBrowsableMediaItem(MEDIA_ID_SMARTPLAYS),
                                createBrowsableMediaItem(MEDIA_ID_FEEDS)))
                        .subscribeOn(Schedulers.io())
                        .subscribe(items -> future.set(LibraryResult.ofItemList(items, params)),
                                future::setException);
                return future;
            case MEDIA_ID_FEEDS:
                Single.fromCallable(this::loadFeedsOverview)
                        .subscribeOn(Schedulers.io())
                        .subscribe(items -> future.set(LibraryResult.ofItemList(items, params)),
                                future::setException);
                return future;
            case MEDIA_ID_WHAT_TO_PLAY:
                Single.fromCallable(this::loadWhatToPlay)
                        .subscribeOn(Schedulers.io())
                        .subscribe(items -> future.set(LibraryResult.ofItemList(items, params)),
                                future::setException);
                return future;
            case MEDIA_ID_SMARTPLAYS:
                Single.fromCallable(this::loadSmartPlays)
                        .subscribeOn(Schedulers.io())
                        .subscribe(items -> future.set(LibraryResult.ofItemList(items, params)),
                                future::setException);
                return future;
            case MEDIA_ID_SUBSCRIPTIONS:
                Single.fromCallable(DBReader::getFeedList)
                        .subscribeOn(Schedulers.io())
                        .subscribe(
                                items -> {
                                    ImmutableList.Builder<MediaItem> builder = new ImmutableList.Builder<>();
                                    for (Feed feed : items) {
                                        if (feed.getState() == Feed.STATE_SUBSCRIBED) {
                                            builder.add(MediaItemAdapter.fromFeed(context, feed));
                                        }
                                    }
                                    future.set(LibraryResult.ofItemList(builder.build(), params));
                                },
                                future::setException);
                return future;
            case MEDIA_ID_CONTINUE_LISTENING:
                Single.fromCallable(
                                () -> DBReader.getPausedQueue(CONTINUE_LISTENING_NUM_EPISODES))
                        .subscribeOn(Schedulers.io())
                        .subscribe(
                                items -> future.set(LibraryResult.ofItemList(
                                        MediaItemAdapter.fromItemList(context, items), params)),
                                error -> {
                                    Log.e(TAG, "Failed to load continue listening", error);
                                    future.set(LibraryResult.ofItemList(ImmutableList.of(), params));
                                }
                        );
                return future;
            default: // Episodes lists
                Single.fromCallable(() -> {
                    if (parentId.startsWith(MediaItemAdapter.MEDIA_ID_FEED_PREFIX)) {
                        long feedId = Long.parseLong(parentId.split(":")[1]);
                        return DBReader.getFeed(feedId, true, page * pageSize, pageSize).getItems();
                    }
                    return switch (parentId) {
                        case MEDIA_ID_QUEUE -> DBReader.getQueue();
                        case MEDIA_ID_DOWNLOADS -> DBReader.getEpisodes(page * pageSize, pageSize,
                                new FeedItemFilter(FeedItemFilter.DOWNLOADED),
                                UserPreferences.getDownloadsSortedOrder());
                        case MEDIA_ID_EPISODES -> DBReader.getEpisodes(page * pageSize, pageSize,
                                new FeedItemFilter(UserPreferences.getPrefFilterAllEpisodes()),
                                UserPreferences.getAllEpisodesSortOrder());
                        default -> throw new IllegalArgumentException("Unknown parentId: " + parentId);
                    };
                })
                        .subscribeOn(Schedulers.io())
                        .subscribe(items -> future.set(LibraryResult.ofItemList(
                                        MediaItemAdapter.fromItemList(context, items), params)),
                                future::setException);
                return future;
        }
    }

    @Override
    @NonNull
    public ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> onGetSearchResult(
            @NonNull MediaLibraryService.MediaLibrarySession session, @NonNull MediaSession.ControllerInfo browser,
            @NonNull String query, int page, int pageSize, @Nullable MediaLibraryService.LibraryParams params) {
        SettableFuture<LibraryResult<ImmutableList<MediaItem>>> future = SettableFuture.create();
        Single.fromCallable(() ->
                        DBReader.searchFeedItems(0, query, FeedItemFilter.unfiltered()))
                .subscribeOn(Schedulers.io())
                .subscribe(items -> future.set(LibraryResult.ofItemList(
                                MediaItemAdapter.fromItemList(context, items), params)),
                        future::setException);
        return future;
    }

    @Override
    @NonNull
    public ListenableFuture<LibraryResult<Void>> onSearch(@NonNull MediaLibraryService.MediaLibrarySession session,
              @NonNull MediaSession.ControllerInfo browser, @NonNull String query,
              @Nullable MediaLibraryService.LibraryParams params) {
        if (query.isEmpty()) {
            session.notifySearchResultChanged(browser, query, 0, params);
            return Futures.immediateFuture(LibraryResult.ofVoid());
        }
        Single.fromCallable(() -> DBReader.searchFeedItems(0, query, FeedItemFilter.unfiltered()))
                .subscribeOn(Schedulers.io())
                .subscribe(
                        items -> session.notifySearchResultChanged(browser, query, items.size(), params),
                        error -> {
                            Log.e(TAG, "Search failed", error);
                            session.notifySearchResultChanged(browser, query, 0, params);
                        });
        return Futures.immediateFuture(LibraryResult.ofVoid());
    }

    @WorkerThread
    private List<MediaItem> enrichMediaItems(List<MediaItem> mediaItems) {
        ImmutableList.Builder<MediaItem> builder = ImmutableList.builder();
        for (MediaItem item : mediaItems) {
            try {
                long mediaId = Long.parseLong(item.mediaId);
                FeedMedia media = DBReader.getFeedMedia(mediaId);
                if (media == null) {
                    Log.e(TAG, "Media not found for ID: " + mediaId);
                    continue;
                }
                builder.add(MediaItemAdapter.fromPlayable(context, media, false));
            } catch (NumberFormatException e) {
                Log.e(TAG, "Invalid media ID: " + item.mediaId, e);
            }
        }
        return builder.build();
    }

    private ListenableFuture<MediaSession.MediaItemsWithStartPosition> playSmartPlay(
            String mediaId, int index, long startPositionMs) {
        SettableFuture<MediaSession.MediaItemsWithStartPosition> future = SettableFuture.create();
        Maybe.fromCallable(() -> {
            int number = Integer.parseInt(mediaId.substring(MEDIA_ID_SMARTPLAY_PREFIX.length()));
            List<SmartPlay> smartPlays = SmartPlay.loadAll(context);
            if (number < 0 || number >= smartPlays.size()) {
                return null;
            }
            SmartPlay smartPlay = smartPlays.get(number);
            List<FeedItem> items = smartPlay.buildPlaylist();
            if (items.isEmpty()) {
                return null;
            }
            DBWriter.setQueue(items).get();
            SmartPlay.setActiveName(context, smartPlay.name);
            return items.get(0).getMedia();
        })
                .subscribeOn(Schedulers.io())
                .subscribe(media -> {
                    long startPosition = SkipUtils.skipIntroIfNecessary(context, media);
                    startPosition = RewindAfterPauseUtils.calculatePositionWithRewind(
                            (int) startPosition, media.getLastPlayedTimeStatistics());
                    future.set(new MediaSession.MediaItemsWithStartPosition(
                            Collections.singletonList(MediaItemAdapter.fromPlayable(context, media, false)),
                            0, startPosition));
                }, error -> {
                    Log.e(TAG, "SmartPlay failed", error);
                    future.set(new MediaSession.MediaItemsWithStartPosition(
                            Collections.emptyList(), index, startPositionMs));
                }, () -> future.set(new MediaSession.MediaItemsWithStartPosition(
                        Collections.emptyList(), index, startPositionMs)));
        return future;
    }

    @WorkerThread
    private List<Feed> sortedSubscribedFeeds() {
        List<Feed> feeds = new ArrayList<>();
        for (Feed feed : DBReader.getFeedList()) {
            if (feed.getState() == Feed.STATE_SUBSCRIBED) {
                feeds.add(feed);
            }
        }
        Collections.sort(feeds, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                a.getTitle() == null ? "" : a.getTitle(), b.getTitle() == null ? "" : b.getTitle()));
        return feeds;
    }

    @WorkerThread
    private ImmutableList<MediaItem> loadFeedsOverview() {
        TreeSet<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Feed feed : sortedSubscribedFeeds()) {
            tags.addAll(feed.getPreferences().getTags());
        }
        tags.remove(FeedPreferences.TAG_ROOT);
        ImmutableList.Builder<MediaItem> builder = new ImmutableList.Builder<>();
        for (String tag : tags) {
            builder.add(createBrowsableMediaItem(MEDIA_ID_TAG_PREFIX + tag));
        }
        builder.add(createBrowsableMediaItem(MEDIA_ID_SUBSCRIPTIONS));
        builder.add(createBrowsableMediaItem(MEDIA_ID_DOWNLOADS));
        builder.add(createBrowsableMediaItem(MEDIA_ID_EPISODES));
        return builder.build();
    }

    @WorkerThread
    private ImmutableList<MediaItem> loadWhatToPlay() {
        Set<Long> shown = new HashSet<>();
        ImmutableList.Builder<MediaItem> builder = new ImmutableList.Builder<>();
        addGroup(builder, shown, context.getString(R.string.what_to_play_newest),
                DBReader.getEpisodes(0, WHAT_TO_PLAY_NUM_EPISODES,
                        new FeedItemFilter(FeedItemFilter.UNPLAYED), SortOrder.DATE_NEW_OLD));
        List<FeedItem> recent = DBReader.getEpisodes(0, Integer.MAX_VALUE,
                new FeedItemFilter(FeedItemFilter.PAUSED), SortOrder.DATE_NEW_OLD);
        Collections.sort(recent, (a, b) -> Long.compare(
                b.getMedia() != null ? b.getMedia().getLastPlayedTimeStatistics() : 0,
                a.getMedia() != null ? a.getMedia().getLastPlayedTimeStatistics() : 0));
        if (recent.size() > WHAT_TO_PLAY_NUM_EPISODES) {
            recent = recent.subList(0, WHAT_TO_PLAY_NUM_EPISODES);
        }
        addGroup(builder, shown, context.getString(R.string.what_to_play_recent), recent);
        addGroup(builder, shown, context.getString(R.string.favorite_episodes_label),
                DBReader.getEpisodes(0, Integer.MAX_VALUE, new FeedItemFilter(
                        FeedItemFilter.IS_FAVORITE, FeedItemFilter.INCLUDE_ALL_FEED_STATES), SortOrder.DATE_NEW_OLD));
        return builder.build();
    }

    private void addGroup(ImmutableList.Builder<MediaItem> builder, Set<Long> shown,
                          String title, List<FeedItem> items) {
        List<FeedItem> unique = new ArrayList<>();
        for (FeedItem item : items) {
            if (shown.add(item.getId())) {
                unique.add(item);
            }
        }
        for (MediaItem mediaItem : MediaItemAdapter.fromItemList(context, unique)) {
            Bundle extras = mediaItem.mediaMetadata.extras != null
                    ? new Bundle(mediaItem.mediaMetadata.extras) : new Bundle();
            extras.putString(MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title);
            builder.add(mediaItem.buildUpon()
                    .setMediaMetadata(mediaItem.mediaMetadata.buildUpon().setExtras(extras).build())
                    .build());
        }
    }

    @WorkerThread
    private ImmutableList<MediaItem> loadSmartPlays() {
        String active = SmartPlay.getActiveName(context);
        List<SmartPlay> smartPlays = SmartPlay.loadAll(context);
        ImmutableList.Builder<MediaItem> builder = new ImmutableList.Builder<>();
        for (int i = 0; i < smartPlays.size(); i++) {
            SmartPlay smartPlay = smartPlays.get(i);
            MediaItem item = MediaItemAdapter.from(context, MEDIA_ID_SMARTPLAY_PREFIX + i, smartPlay.name,
                    R.drawable.ic_playlist_play_black, smartPlay.name.equals(active) ? "♥" : null);
            builder.add(item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon()
                    .setIsBrowsable(false).setIsPlayable(true).build()).build());
        }
        return builder.build();
    }

    @WorkerThread
    private MediaItem createBrowsableMediaItem(String id) {
        if (id.startsWith(MEDIA_ID_TAG_PREFIX)) {
            return MediaItemAdapter.from(context, id, id.substring(MEDIA_ID_TAG_PREFIX.length()),
                    R.drawable.ic_subscriptions_black, null);
        }
        if (id.startsWith(MediaItemAdapter.MEDIA_ID_FEED_PREFIX)) {
            long feedId = Long.parseLong(id.split(":")[1]);
            Feed feed = DBReader.getFeed(feedId, false, 0, 0);
            return MediaItemAdapter.fromFeed(context, feed);
        }
        switch (id) {
            case MEDIA_ID_ROOT:
                return MediaItemAdapter.from(context, MEDIA_ID_ROOT,
                        context.getString(R.string.app_name), R.drawable.ic_notification, null);
            case MEDIA_ID_QUEUE: {
                int numEpisodes = DBReader.getTotalEpisodeCount(new FeedItemFilter(FeedItemFilter.QUEUED));
                return MediaItemAdapter.from(context, MEDIA_ID_QUEUE,
                        context.getString(R.string.queue_label), R.drawable.ic_playlist_play_black,
                        context.getResources().getQuantityString(R.plurals.num_episodes, numEpisodes, numEpisodes));
            }
            case MEDIA_ID_DOWNLOADS: {
                int numEpisodes = DBReader.getTotalEpisodeCount(new FeedItemFilter(FeedItemFilter.DOWNLOADED));
                return MediaItemAdapter.from(context, MEDIA_ID_DOWNLOADS,
                        context.getString(R.string.downloads_label), R.drawable.ic_download_black,
                        context.getResources().getQuantityString(R.plurals.num_episodes, numEpisodes, numEpisodes));
            }
            case MEDIA_ID_EPISODES: {
                int numEpisodes = DBReader.getTotalEpisodeCount(new FeedItemFilter());
                return MediaItemAdapter.from(context, MEDIA_ID_EPISODES,
                        context.getString(R.string.episodes_label), R.drawable.ic_feed_black,
                        context.getResources().getQuantityString(R.plurals.num_episodes, numEpisodes, numEpisodes));
            }
            case MEDIA_ID_SUBSCRIPTIONS:
                return MediaItemAdapter.from(context, MEDIA_ID_SUBSCRIPTIONS,
                        context.getString(R.string.subscriptions_label), R.drawable.ic_subscriptions_black, null);
            case MEDIA_ID_CONTINUE_LISTENING:
                return MediaItemAdapter.from(context, MEDIA_ID_CONTINUE_LISTENING,
                        context.getString(R.string.current_playing_episode), R.drawable.ic_play_48dp_black, null);
            case MEDIA_ID_WHAT_TO_PLAY:
                return MediaItemAdapter.from(context, MEDIA_ID_WHAT_TO_PLAY,
                        context.getString(R.string.what_to_play_label), R.drawable.ic_play_48dp_black, null);
            case MEDIA_ID_SMARTPLAYS:
                return MediaItemAdapter.from(context, MEDIA_ID_SMARTPLAYS,
                        context.getString(R.string.smartplay_label), R.drawable.ic_playlist_play_black, null);
            case MEDIA_ID_FEEDS:
                return MediaItemAdapter.from(context, MEDIA_ID_FEEDS,
                        context.getString(R.string.feeds_label), R.drawable.ic_subscriptions_black, null);
            default:
                throw new IllegalArgumentException("ID not known: " + id);
        }
    }
}
