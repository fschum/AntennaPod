package de.danoeh.antennapod.ui.screen.subscriptions;

import android.app.Activity;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import java.util.List;
import java.util.Collections;
import java.util.ArrayList;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.CoverLoader;
import de.danoeh.antennapod.ui.common.DateFormatter;
import de.danoeh.antennapod.ui.common.ThemeUtils;
import java.util.Date;

import java.lang.ref.WeakReference;
import java.text.NumberFormat;

public class SubscriptionViewHolder extends RecyclerView.ViewHolder {
    public final TextView title;
    public final ImageView coverImage;
    public final TextView count;
    public final TextView queueCount;
    public final View listCoverCard;
    public final TextView tagsLabel;
    public final TextView infoLabel;
    public final TextView fallbackTitle;
    public final ImageView gradient;
    public final ImageView selectIcon;
    public final CardView card;
    public final View errorIcon;
    public final WeakReference<Activity> mainActivityRef;

    public SubscriptionViewHolder(@NonNull View itemView, Activity mainActivity) {
        super(itemView);
        title = itemView.findViewById(R.id.titleLabel);
        coverImage = itemView.findViewById(R.id.coverImage);
        count = itemView.findViewById(R.id.countViewPill);
        queueCount = itemView.findViewById(R.id.queueCountPill);
        listCoverCard = itemView.findViewById(R.id.listCoverCard);
        tagsLabel = itemView.findViewById(R.id.tagsLabel);
        infoLabel = itemView.findViewById(R.id.infoLabel);
        fallbackTitle = itemView.findViewById(R.id.fallbackTitleLabel);
        gradient = itemView.findViewById(R.id.gradientOverlay);
        selectIcon = itemView.findViewById(R.id.selectedIcon);
        card = itemView.findViewById(R.id.outerContainer);
        errorIcon = itemView.findViewById(R.id.errorIcon);
        this.mainActivityRef = new WeakReference<>(mainActivity);
    }

    public void bindInfo(int newCount, long latestPubDate) {
        if (infoLabel == null) {
            return;
        }
        List<String> parts = new ArrayList<>();
        if (newCount > 0) {
            parts.add(itemView.getContext().getString(R.string.subscription_info_new, newCount));
        }
        if (latestPubDate > 0) {
            parts.add(DateFormatter.formatAbbrev(itemView.getContext(), new Date(latestPubDate)));
        }
        infoLabel.setText(TextUtils.join(" · ", parts));
        infoLabel.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);
    }

    public void bind(Feed feed, int columnCount, int counter) {
        bind(feed, columnCount, counter, 0);
    }

    public void bind(Feed feed, int columnCount, int counter, int queueCounter) {
        if (listCoverCard != null) {
            String size = UserPreferences.getListImageSize();
            listCoverCard.setVisibility(UserPreferences.LIST_IMAGE_NONE.equals(size) ? View.GONE : View.VISIBLE);
            int px = (int) ((UserPreferences.LIST_IMAGE_SMALL.equals(size) ? 36 : 56)
                    * itemView.getResources().getDisplayMetrics().density);
            ViewGroup.LayoutParams params = listCoverCard.getLayoutParams();
            if (params.width != px) {
                params.width = px;
                params.height = px;
                listCoverCard.setLayoutParams(params);
            }
        }
        if (queueCount != null) {
            if (queueCounter > 0) {
                queueCount.setText(NumberFormat.getInstance().format(queueCounter));
                Drawable icon = AppCompatResources.getDrawable(itemView.getContext(), R.drawable.ic_playlist_play);
                if (icon != null) {
                    icon = DrawableCompat.wrap(icon.mutate());
                    DrawableCompat.setTint(icon, queueCount.getCurrentTextColor());
                    int size = (int) (queueCount.getTextSize() * 1.2f);
                    icon.setBounds(0, 0, size, size);
                }
                queueCount.setCompoundDrawablesRelative(icon, null, null, null);
                queueCount.setVisibility(View.VISIBLE);
            } else {
                queueCount.setVisibility(View.GONE);
            }
        }
        title.setText(feed.getTitle());
        fallbackTitle.setText(feed.getTitle());
        coverImage.setContentDescription(feed.getTitle());
        if (counter > 0) {
            count.setText(NumberFormat.getInstance().format(counter));
            count.setVisibility(View.VISIBLE);
        } else {
            count.setVisibility(View.GONE);
        }

        CoverLoader coverLoader = new CoverLoader();
        boolean textAndImageCombined = feed.isLocalFeed() && feed.getImageUrl() != null
                && feed.getImageUrl().startsWith(Feed.PREFIX_GENERATIVE_COVER);
        coverLoader.withUri(feed.getImageUrl());
        errorIcon.setVisibility(feed.hasLastUpdateFailed() ? View.VISIBLE : View.GONE);

        if (UserPreferences.shouldShowSubscriptionTitle() || columnCount == 1) {
            // No need for fallback title when already showing title
            fallbackTitle.setVisibility(View.GONE);
        } else {
            coverLoader.withPlaceholderView(fallbackTitle, textAndImageCombined);
        }
        coverLoader.withCoverView(coverImage);
        coverLoader.load();

        if (card != null) {
            card.setCardBackgroundColor(ThemeUtils.getColorFromAttr(
                    mainActivityRef.get(), R.attr.colorSurfaceContainer));
        }

        int textPadding = columnCount <= 3 ? 16 : 8;
        title.setPadding(textPadding, textPadding, textPadding, textPadding);
        if (tagsLabel != null) {
            List<String> tags = new ArrayList<>();
            if (feed.getPreferences() != null) {
                tags.addAll(feed.getPreferences().getTags());
            }
            tags.remove(FeedPreferences.TAG_ROOT);
            Collections.sort(tags, String.CASE_INSENSITIVE_ORDER);
            tagsLabel.setText(TextUtils.join(" \u00b7 ", tags));
            tagsLabel.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
            tagsLabel.setPadding(textPadding, 0, textPadding, textPadding);
            if (!tags.isEmpty()) {
                title.setPadding(textPadding, textPadding, textPadding, textPadding / 4);
            }
        }
        fallbackTitle.setPadding(textPadding, textPadding, textPadding, textPadding);
        if (infoLabel != null) {
            infoLabel.setPadding(textPadding, 0, textPadding, 0);
            title.setPadding(textPadding, textPadding, textPadding, textPadding / 4);
        }

        int textSize = 14;
        if (columnCount == 3) {
            textSize = 15;
        } else if (columnCount == 2) {
            textSize = 16;
        }
        title.setTextSize(textSize);
        fallbackTitle.setTextSize(textSize);
    }
}