package de.danoeh.antennapod.ui.episodeslist;

import de.danoeh.antennapod.model.feed.FeedItem;

/**
 * Placeholder in an episode list that is shown as a collapsible tag section header.
 */
public class EpisodeSectionItem extends FeedItem {
    private final String tag;
    private final int count;
    private final boolean collapsed;

    public EpisodeSectionItem(long id, String tag, int count, boolean collapsed) {
        super();
        setId(id);
        this.tag = tag;
        this.count = count;
        this.collapsed = collapsed;
    }

    public String getTag() {
        return tag;
    }

    public int getCount() {
        return count;
    }

    public boolean isCollapsed() {
        return collapsed;
    }
}
