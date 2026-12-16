package de.danoeh.antennapod.ui.screen.subscriptions;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.RecyclerView;
import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.storage.database.NavDrawerData;
import de.danoeh.antennapod.storage.preferences.UserPreferences;
import de.danoeh.antennapod.ui.SelectableAdapter;
import de.danoeh.antennapod.ui.common.ThemeUtils;
import de.danoeh.antennapod.ui.screen.feed.FeedItemlistFragment;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adapter for subscriptions
 */
public class SubscriptionsRecyclerAdapter extends SelectableAdapter<SubscriptionViewHolder> {
    private final WeakReference<MainActivity> mainActivityRef;
    private List<Object> listItems;
    private Map<Long, Integer> feedCounters;
    private Map<Long, Integer> queueCounts = Map.of();
    private Map<Long, Integer> newCounts = Map.of();
    private Map<Long, Long> latestPubDates = Map.of();
    private int columnCount = 3;
    private final boolean grouped;
    private List<NavDrawerData.TagItem> sections = new ArrayList<>();
    private final Set<String> collapsedSections = new HashSet<>();

    public SubscriptionsRecyclerAdapter(MainActivity mainActivity) {
        this(mainActivity, false);
    }

    public SubscriptionsRecyclerAdapter(MainActivity mainActivity, boolean grouped) {
        super(mainActivity);
        this.grouped = grouped;
        this.mainActivityRef = new WeakReference<>(mainActivity);
        this.listItems = new ArrayList<>();
        this.feedCounters = Map.of();
        setHasStableIds(!grouped);
    }

    public void setQueueCounts(Map<Long, Integer> queueCounts) {
        this.queueCounts = queueCounts;
    }

    public void setFeedInfo(Map<Long, Integer> newCounts, Map<Long, Long> latestPubDates) {
        this.newCounts = newCounts;
        this.latestPubDates = latestPubDates;
    }

    public void setColumnCount(int columnCount) {
        this.columnCount = columnCount;
    }

    public Object getItem(int position) {
        return listItems.get(position);
    }

    @NonNull
    @Override
    public SubscriptionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == R.id.view_type_subscription_section) {
            View itemView = LayoutInflater.from(mainActivityRef.get())
                    .inflate(R.layout.subscription_section_header, parent, false);
            return new SubscriptionViewHolder(itemView, mainActivityRef.get());
        }
        if (viewType == R.id.view_type_subscription_list) {
            View itemView = LayoutInflater.from(mainActivityRef.get())
                    .inflate(R.layout.subscription_list_item, parent, false);
            return new SubscriptionViewHolder(itemView, mainActivityRef.get());
        }
        View itemView = LayoutInflater.from(mainActivityRef.get())
                .inflate(R.layout.subscription_grid_item, parent, false);
        itemView.findViewById(R.id.titleLabel).setVisibility(
                viewType == R.id.view_type_subscription_grid_with_title ? View.VISIBLE : View.GONE);
        return new SubscriptionViewHolder(itemView, mainActivityRef.get());
    }

    @Override
    public void onBindViewHolder(@NonNull SubscriptionViewHolder holder, int position) {
        if (listItems.get(position) instanceof NavDrawerData.TagItem) {
            bindSection(holder, (NavDrawerData.TagItem) listItems.get(position));
            return;
        }
        Feed feed = (Feed) listItems.get(position);
        holder.bind(feed, columnCount, feedCounters.containsKey(feed.getId()) ? feedCounters.get(feed.getId()) : 0,
                queueCounts.containsKey(feed.getId()) ? queueCounts.get(feed.getId()) : 0);
        holder.bindInfo(newCounts.containsKey(feed.getId()) ? newCounts.get(feed.getId()) : 0,
                latestPubDates.containsKey(feed.getId()) ? latestPubDates.get(feed.getId()) : 0);
        int cardMargin = 0;
        if (inActionMode()) {
            if (holder.selectIcon != null) {
                holder.selectIcon.setVisibility(View.VISIBLE);
                holder.gradient.setVisibility(View.VISIBLE);
                holder.itemView.setSelected(isSelected(position));
                holder.selectIcon.setImageResource(isSelected(position)
                        ? R.drawable.circle_checked : R.drawable.circle_unchecked);
                cardMargin = isSelected(position) ? (int) convertDpToPixel(
                        holder.itemView.getContext(), 12f) : 0;
                holder.count.setVisibility(View.GONE);
            } else {
                holder.itemView.setSelected(isSelected(position));
                holder.itemView.setBackgroundResource(android.R.color.transparent);
                if (isSelected(position)) {
                    holder.itemView.setBackgroundColor(0x88000000
                            + (0xffffff & ThemeUtils.getColorFromAttr(mainActivityRef.get(), R.attr.colorAccent)));
                }
            }
        } else {
            holder.itemView.setSelected(false);
            holder.itemView.setBackgroundResource(android.R.color.transparent);
            if (holder.selectIcon != null) {
                holder.selectIcon.setVisibility(View.GONE);
                holder.gradient.setVisibility(View.GONE);
            }
        }
        animateCardMargin(holder, cardMargin);

        if (hasSections()) {
            // Long-press is handled by the drag helper: dragging moves the feed, releasing selects it
            holder.itemView.setOnLongClickListener(null);
            holder.itemView.setLongClickable(false);
        } else
        holder.itemView.setOnLongClickListener(v -> {
            if (!inActionMode()) {
                startSelectMode(holder.getBindingAdapterPosition());
                return true;
            }
            return false;
        });
        holder.itemView.setOnClickListener(v -> {
            if (inActionMode()) {
                toggleSelection(holder.getBindingAdapterPosition());
            } else {
                Fragment fragment = FeedItemlistFragment.newInstance(feed.getId());
                mainActivityRef.get().loadChildFragment(fragment);
            }
        });
    }

    private void bindSection(@NonNull SubscriptionViewHolder holder, NavDrawerData.TagItem section) {
        TextView title = holder.itemView.findViewById(R.id.sectionTitle);
        TextView count = holder.itemView.findViewById(R.id.sectionCount);
        ImageView arrow = holder.itemView.findViewById(R.id.sectionArrow);
        title.setText(FeedPreferences.TAG_UNTAGGED.equals(section.getTitle())
                ? holder.itemView.getContext().getString(R.string.tag_untagged) : section.getTitle());
        count.setText(String.valueOf(section.getFeeds().size()));
        boolean collapsed = collapsedSections.contains(section.getTitle());
        arrow.setRotation(collapsed ? -90 : 0);
        holder.itemView.setOnLongClickListener(v -> {
            onSectionLongClick(section.getTitle(), v);
            return true;
        });
        holder.itemView.setOnClickListener(v -> {
            if (!collapsedSections.remove(section.getTitle())) {
                collapsedSections.add(section.getTitle());
            }
            onSectionCollapsedChanged(collapsedSections);
            rebuildSections();
        });
    }

    protected void onSectionCollapsedChanged(Set<String> collapsed) {
    }

    protected void onSectionLongClick(String tag, View anchor) {
    }

    public boolean hasSections() {
        return grouped && !listItems.isEmpty() && listItems.get(0) instanceof NavDrawerData.TagItem;
    }

    /** Tag of the section the given position belongs to. */
    public String getSectionAt(int position) {
        for (int i = Math.min(position, listItems.size() - 1); i >= 0; i--) {
            if (listItems.get(i) instanceof NavDrawerData.TagItem) {
                return ((NavDrawerData.TagItem) listItems.get(i)).getTitle();
            }
        }
        return null;
    }

    public boolean moveItem(int from, int to) {
        if (to <= 0 || from <= 0 || from >= listItems.size() || to >= listItems.size()) {
            return false;
        }
        listItems.add(to, listItems.remove(from));
        notifyItemMoved(from, to);
        return true;
    }

    public boolean isSection(int position) {
        return position >= 0 && position < listItems.size() && listItems.get(position) instanceof NavDrawerData.TagItem;
    }

    public void setSections(List<NavDrawerData.TagItem> sections, Map<Long, Integer> feedCounters,
                            Set<String> collapsed) {
        this.sections = sections;
        this.feedCounters = feedCounters;
        collapsedSections.clear();
        collapsedSections.addAll(collapsed);
        rebuildSections();
    }

    public void rebuildSections() {
        List<Object> items = new ArrayList<>();
        Map<Long, Feed> unique = new LinkedHashMap<>();
        for (NavDrawerData.TagItem section : sections) {
            items.add(section);
            for (Feed feed : section.getFeeds()) {
                unique.put(feed.getId(), feed);
                if (!collapsedSections.contains(section.getTitle())) {
                    items.add(feed);
                }
            }
        }
        listItems = items;
        setTotalNumberOfItems(unique.size());
        notifyDataSetChanged();
    }

    @Override
    public void setSelected(int pos, boolean selected) {
        if (!isSection(pos)) {
            super.setSelected(pos, selected);
        }
    }

    @Override
    protected void toggleSelection(int pos) {
        setSelected(pos, !isSelected(pos));
        if (grouped) {
            long id = getItemId(pos);
            for (int i = 0; i < listItems.size(); i++) {
                if (getItemId(i) == id) {
                    notifyItemChanged(i, Boolean.TRUE);
                }
            }
        } else {
            notifyItemChanged(pos, Boolean.TRUE);
        }
        if (getSelectedCount() == 0) {
            endSelectMode();
        }
    }

    @Override
    public void onBindViewHolder(@NonNull SubscriptionViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.isEmpty() || holder.selectIcon == null) {
            super.onBindViewHolder(holder, position, payloads);
            return;
        }
        holder.itemView.setSelected(isSelected(position));
        holder.selectIcon.setImageResource(isSelected(position)
                ? R.drawable.circle_checked : R.drawable.circle_unchecked);
        int targetMargin = isSelected(position)
                ? (int) convertDpToPixel(holder.itemView.getContext(), 12f) : 0;
        animateCardMargin(holder, targetMargin);
    }

    private void animateCardMargin(@NonNull SubscriptionViewHolder holder, int targetMargin) {
        if (holder.selectIcon == null) {
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) holder.card.getLayoutParams();
        int startMargin = params.leftMargin;
        if (startMargin == targetMargin) {
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(startMargin, targetMargin);
        animator.setDuration(100);
        animator.addUpdateListener(a -> {
            int margin = (int) a.getAnimatedValue();
            params.leftMargin = margin;
            params.topMargin = margin;
            params.rightMargin = margin;
            params.bottomMargin = margin;
            holder.card.setLayoutParams(params);
        });
        animator.start();
    }

    @Override
    public int getItemCount() {
        return listItems.size();
    }

    @Override
    public long getItemId(int position) {
        if (position >= listItems.size()) {
            return RecyclerView.NO_ID; // Dummy views
        }
        if (isSection(position)) {
            return -1000L - position;
        }
        return ((Feed) listItems.get(position)).getId();
    }

    public List<Feed> getSelectedItems() {
        Map<Long, Feed> items = new LinkedHashMap<>();
        for (int i = 0; i < getItemCount(); i++) {
            if (!isSection(i) && isSelected(i)) {
                Feed feed = (Feed) listItems.get(i);
                items.put(feed.getId(), feed);
            }
        }
        return new ArrayList<>(items.values());
    }

    public void setItems(List<Feed> listItems, Map<Long, Integer> feedCounters) {
        this.listItems = new ArrayList<>(listItems);
        this.feedCounters = feedCounters;
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        if (isSection(position)) {
            return R.id.view_type_subscription_section;
        } else if (columnCount == 1) {
            return R.id.view_type_subscription_list;
        } else if (UserPreferences.shouldShowSubscriptionTitle()) {
            return R.id.view_type_subscription_grid_with_title;
        } else {
            return R.id.view_type_subscription_grid_without_title;
        }
    }

    public static float convertDpToPixel(Context context, float dp) {
        return dp * context.getResources().getDisplayMetrics().density;
    }

    public static class GridDividerItemDecorator extends RecyclerView.ItemDecoration {
        @Override
        public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            super.onDraw(c, parent, state);
        }

        @Override
        public void getItemOffsets(@NonNull Rect outRect,
                                   @NonNull View view,
                                   @NonNull RecyclerView parent,
                                   @NonNull RecyclerView.State state) {
            super.getItemOffsets(outRect, view, parent, state);
            Context context = parent.getContext();
            int insetOffset = (int) convertDpToPixel(context, 1f);
            outRect.set(insetOffset, insetOffset, insetOffset, insetOffset);
        }
    }
}
