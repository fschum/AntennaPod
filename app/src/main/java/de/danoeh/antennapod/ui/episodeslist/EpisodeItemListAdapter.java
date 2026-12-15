package de.danoeh.antennapod.ui.episodeslist;

import android.app.Activity;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.InputDevice;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;

import de.danoeh.antennapod.ui.SelectableAdapter;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.danoeh.antennapod.R;
import de.danoeh.antennapod.activity.MainActivity;
import de.danoeh.antennapod.model.feed.FeedItem;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.ui.screen.episode.ItemPagerFragment;

/**
 * List adapter for the list of new episodes.
 */
public class EpisodeItemListAdapter extends SelectableAdapter<EpisodeItemViewHolder>
        implements View.OnCreateContextMenuListener {

    private final WeakReference<FragmentActivity> mainActivityRef;
    private List<FeedItem> episodes = new ArrayList<>();
    private FeedItem longPressedItem;
    int longPressedPosition = 0; // used to init actionMode
    private int dummyViews = 0;

    public EpisodeItemListAdapter(FragmentActivity mainActivity) {
        super(mainActivity);
        this.mainActivityRef = new WeakReference<>(mainActivity);
        setHasStableIds(true);
    }

    public void setDummyViews(int dummyViews) {
        this.dummyViews = dummyViews;
        notifyDataSetChanged();
    }

    public void updateItems(List<FeedItem> items) {
        episodes = items;
        notifyDataSetChanged();
        onSelectedItemsUpdated();
    }

    @Override
    public final int getItemViewType(int position) {
        if (isSection(position)) {
            return R.id.view_type_episode_section;
        }
        return R.id.view_type_episode_item;
    }

    @NonNull
    @Override
    public final EpisodeItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        EpisodeItemViewHolder holder = new EpisodeItemViewHolder(mainActivityRef.get(), parent);
        if (viewType == R.id.view_type_episode_section) {
            holder.container.setVisibility(View.GONE);
            View header = LayoutInflater.from(mainActivityRef.get())
                    .inflate(R.layout.subscription_section_header, (ViewGroup) holder.itemView, false);
            ((ViewGroup) holder.itemView).addView(header);
        }
        return holder;
    }

    @Override
    public final void onBindViewHolder(EpisodeItemViewHolder holder, int pos) {
        if (pos >= episodes.size()) {
            beforeBindViewHolder(holder, pos);
            holder.bindDummy();
            afterBindViewHolder(holder, pos);
            holder.hideSeparatorIfNecessary();
            return;
        }

        if (isSection(pos)) {
            bindSection(holder, (EpisodeSectionItem) episodes.get(pos));
            return;
        }

        // Reset state of recycled views
        holder.coverHolder.setVisibility(View.VISIBLE);
        holder.applyCoverSize();
        holder.dragHandle.setVisibility(View.GONE);

        beforeBindViewHolder(holder, pos);

        FeedItem item = episodes.get(pos);
        holder.bind(item);

        holder.itemView.setOnClickListener(v -> {
            if (!inActionMode()) {
                if (mainActivityRef.get() instanceof MainActivity) {
                    ((MainActivity) mainActivityRef.get())
                            .loadChildFragment(ItemPagerFragment.newInstance(getEpisodesWithoutSections(), item));
                } else {
                    ItemPagerFragment fragment = ItemPagerFragment.newInstance(getEpisodesWithoutSections(), item);
                    mainActivityRef.get().getSupportFragmentManager()
                            .beginTransaction()
                            .replace(R.id.fragmentContainer, fragment, "Items")
                            .addToBackStack("Items")
                            .commitAllowingStateLoss();
                }
            } else {
                toggleSelection(holder.getBindingAdapterPosition());
            }
        });
        holder.itemView.setOnCreateContextMenuListener(this);
        holder.itemView.setOnLongClickListener(v -> {
            longPressedItem = item;
            longPressedPosition = holder.getBindingAdapterPosition();
            return false;
        });
        holder.itemView.setOnTouchListener((v, e) -> {
            if (e.isFromSource(InputDevice.SOURCE_MOUSE)
                    && e.getButtonState() == MotionEvent.BUTTON_SECONDARY) {
                longPressedItem = item;
                longPressedPosition = holder.getBindingAdapterPosition();
                return false;
            }
            return false;
        });

        holder.itemView.setSelected(false);
        if (inActionMode()) {
            holder.itemView.setActivated(false);
            holder.secondaryActionButton.setOnClickListener(
                    v -> toggleSelection(holder.getBindingAdapterPosition()));
            if (isSelected(pos)) {
                holder.itemView.setSelected(true);
            }
        }
        boolean isHighlighted = holder.itemView.isActivated() || holder.itemView.isSelected();
        holder.container.setAlpha(item.isPlayed() && !isHighlighted ? 0.5f : 1.0f);

        afterBindViewHolder(holder, pos);
        holder.hideSeparatorIfNecessary();
    }

    private void bindSection(EpisodeItemViewHolder holder, EpisodeSectionItem section) {
        TextView title = holder.itemView.findViewById(R.id.sectionTitle);
        TextView count = holder.itemView.findViewById(R.id.sectionCount);
        ImageView arrow = holder.itemView.findViewById(R.id.sectionArrow);
        title.setText(FeedPreferences.TAG_UNTAGGED.equals(section.getTag())
                ? holder.itemView.getContext().getString(R.string.tag_untagged) : section.getTag());
        count.setText(String.valueOf(section.getCount()));
        arrow.setRotation(section.isCollapsed() ? -90 : 0);
        holder.itemView.setOnClickListener(v -> onSectionClick(section));
        holder.itemView.setOnLongClickListener(v -> {
            onSectionLongClick(section, v);
            return true;
        });
    }

    protected void onSectionClick(EpisodeSectionItem section) {
    }

    protected void onSectionLongClick(EpisodeSectionItem section, View anchor) {
    }

    public boolean isSection(int position) {
        return position >= 0 && position < episodes.size() && episodes.get(position) instanceof EpisodeSectionItem;
    }

    private List<FeedItem> getEpisodesWithoutSections() {
        List<FeedItem> items = new ArrayList<>();
        for (FeedItem episode : episodes) {
            if (!(episode instanceof EpisodeSectionItem)) {
                items.add(episode);
            }
        }
        return items;
    }

    @Override
    public void setSelected(int pos, boolean selected) {
        if (!isSection(pos)) {
            super.setSelected(pos, selected);
        }
    }

    protected void beforeBindViewHolder(EpisodeItemViewHolder holder, int pos) {
    }

    protected void afterBindViewHolder(EpisodeItemViewHolder holder, int pos) {
    }

    @Override
    public void onViewRecycled(@NonNull EpisodeItemViewHolder holder) {
        super.onViewRecycled(holder);
        // Set all listeners to null. This is required to prevent leaking fragments that have set a listener.
        // Activity -> recycledViewPool -> EpisodeItemViewHolder -> Listener -> Fragment (can not be garbage collected)
        holder.itemView.setOnClickListener(null);
        holder.itemView.setOnCreateContextMenuListener(null);
        holder.itemView.setOnLongClickListener(null);
        holder.itemView.setOnTouchListener(null);
        holder.secondaryActionButton.setOnClickListener(null);
        holder.dragHandle.setOnTouchListener(null);
        holder.coverHolder.setOnTouchListener(null);
    }

    /**
     * {@link #notifyItemChanged(int)} is final, so we can not override.
     * Calling {@link #notifyItemChanged(int)} may bind the item to a new ViewHolder and execute a transition.
     * This causes flickering and breaks the download animation that stores the old progress in the View.
     * Instead, we tell the adapter to use partial binding by calling {@link #notifyItemChanged(int, Object)}.
     * We actually ignore the payload and always do a full bind but calling the partial bind method ensures
     * that ViewHolders are always re-used.
     *
     * @param position Position of the item that has changed
     */
    public void notifyItemChangedCompat(int position) {
        notifyItemChanged(position, "foo");
    }

    @Nullable
    public FeedItem getLongPressedItem() {
        return longPressedItem;
    }

    @Override
    public long getItemId(int position) {
        if (position >= episodes.size()) {
            return RecyclerView.NO_ID; // Dummy views
        }
        FeedItem item = episodes.get(position);
        return item != null ? item.getId() : RecyclerView.NO_POSITION;
    }

    @Override
    public int getItemCount() {
        return dummyViews + episodes.size();
    }

    protected FeedItem getItem(int index) {
        return episodes.get(index);
    }

    protected Activity getActivity() {
        return mainActivityRef.get();
    }

    @Override
    public void onCreateContextMenu(final ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        MenuInflater inflater = mainActivityRef.get().getMenuInflater();
        if (inActionMode()) {
            return;
        }
        if (longPressedItem == null) {
            return;
        }
        inflater.inflate(R.menu.feeditemlist_context, menu);
        menu.setHeaderTitle(longPressedItem.getTitle());
        FeedItemMenuHandler.onPrepareMenu(menu, Collections.singletonList(longPressedItem), R.id.skip_episode_item);
    }

    public boolean onContextItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.multi_select) {
            startSelectMode(longPressedPosition);
            return true;
        }
        return false;
    }

    public List<FeedItem> getSelectedItems() {
        List<FeedItem> items = new ArrayList<>();
        for (int i = 0; i < getItemCount(); i++) {
            if (!isSection(i) && isSelected(i)) {
                items.add(getItem(i));
            }
        }
        return items;
    }

}
