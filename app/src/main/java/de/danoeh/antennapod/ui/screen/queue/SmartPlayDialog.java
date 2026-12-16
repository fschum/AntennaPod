package de.danoeh.antennapod.ui.screen.queue;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import de.danoeh.antennapod.R;
import de.danoeh.antennapod.model.feed.Feed;
import de.danoeh.antennapod.model.feed.FeedPreferences;
import de.danoeh.antennapod.storage.database.DBReader;
import de.danoeh.antennapod.storage.database.SmartPlay;
import de.danoeh.antennapod.storage.database.DBWriter;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class SmartPlayDialog {
    private final Context context;
    private final Runnable onChanged;

    public SmartPlayDialog(Context context, Runnable onChanged) {
        this.context = context;
        this.onChanged = onChanged;
    }

    public void show() {
        List<SmartPlay> smartPlays = SmartPlay.loadAll(context);
        String active = SmartPlay.getActiveName(context);
        List<String> names = new ArrayList<>();
        for (SmartPlay smartPlay : smartPlays) {
            names.add(smartPlay.name.equals(active) ? smartPlay.name + "  ♥" : smartPlay.name);
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.smartplay_label)
                .setItems(names.toArray(new String[0]), (d, which) -> apply(smartPlays.get(which)))
                .setPositiveButton(R.string.smartplay_add, (d, which) -> edit(smartPlays, -1))
                .setNegativeButton(R.string.cancel_label, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getListView().setOnItemLongClickListener(
                (AdapterView<?> parent, View view, int position, long id) -> {
                    PopupMenu popup = new PopupMenu(context, view);
                    popup.getMenu().add(R.string.smartplay_edit).setOnMenuItemClickListener(item -> {
                        dialog.dismiss();
                        edit(smartPlays, position);
                        return true;
                    });
                    popup.getMenu().add(R.string.delete_label).setOnMenuItemClickListener(item -> {
                        dialog.dismiss();
                        smartPlays.remove(position);
                        SmartPlay.saveAll(context, smartPlays);
                        onChanged.run();
                        return true;
                    });
                    popup.show();
                    return true;
                }));
        dialog.show();
    }

    private void apply(SmartPlay smartPlay) {
        Observable.fromCallable(smartPlay::buildPlaylist)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(items -> {
                    if (items.isEmpty()) {
                        Toast.makeText(context, R.string.smartplay_nothing, Toast.LENGTH_LONG).show();
                        return;
                    }
                    SmartPlay.setActiveName(context, smartPlay.name);
                    DBWriter.setQueue(items);
                    onChanged.run();
                }, error -> Toast.makeText(context, error.getMessage(), Toast.LENGTH_LONG).show());
    }

    private void edit(List<SmartPlay> smartPlays, int index) {
        Observable.fromCallable(DBReader::getFeedList)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(feeds -> showEditor(smartPlays, index, feeds),
                        error -> Toast.makeText(context, error.getMessage(), Toast.LENGTH_LONG).show());
    }

    private static class Source {
        final String label;
        final long feedId;
        final String tag;

        Source(String label, long feedId, String tag) {
            this.label = label;
            this.feedId = feedId;
            this.tag = tag;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private void showEditor(List<SmartPlay> smartPlays, int index, List<Feed> feeds) {
        SmartPlay smartPlay = index >= 0 ? smartPlays.get(index).copy() : new SmartPlay("");
        if (smartPlay.rules.isEmpty()) {
            smartPlay.rules.add(new SmartPlay.Rule());
        }
        List<Source> sources = new ArrayList<>();
        TreeSet<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Feed feed : feeds) {
            tags.addAll(feed.getPreferences().getTags());
        }
        tags.remove(FeedPreferences.TAG_ROOT);
        for (String tag : tags) {
            sources.add(new Source(context.getString(R.string.smartplay_category, tag), 0, tag));
        }
        List<Feed> sortedFeeds = new ArrayList<>(feeds);
        Collections.sort(sortedFeeds, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                a.getTitle() == null ? "" : a.getTitle(), b.getTitle() == null ? "" : b.getTitle()));
        for (Feed feed : sortedFeeds) {
            sources.add(new Source(feed.getTitle(), feed.getId(), null));
        }
        if (sources.isEmpty()) {
            Toast.makeText(context, R.string.smartplay_nothing, Toast.LENGTH_LONG).show();
            return;
        }

        int pad = dp(16);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad / 2, pad, 0);
        EditText name = new EditText(context);
        name.setHint(R.string.smartplay_name);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setText(smartPlay.name);
        content.addView(name);
        LinearLayout rulesView = new LinearLayout(context);
        rulesView.setOrientation(LinearLayout.VERTICAL);
        content.addView(rulesView);
        Button addRule = new Button(context);
        addRule.setText(R.string.smartplay_add_rule);
        addRule.setOnClickListener(v -> {
            smartPlay.rules.add(new SmartPlay.Rule());
            fillRules(rulesView, smartPlay, sources);
        });
        content.addView(addRule);
        fillRules(rulesView, smartPlay, sources);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);

        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.smartplay_label)
                .setView(scroll)
                .setPositiveButton(R.string.smartplay_save, null)
                .setNegativeButton(R.string.cancel_label, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String newName = name.getText().toString().trim();
            if (newName.isEmpty()) {
                name.setError(context.getString(R.string.smartplay_name));
                return;
            }
            smartPlay.name = newName;
            if (index >= 0) {
                String oldName = smartPlays.get(index).name;
                if (oldName.equals(SmartPlay.getActiveName(context))) {
                    SmartPlay.setActiveName(context, newName);
                }
                smartPlays.set(index, smartPlay);
            } else {
                smartPlays.add(smartPlay);
            }
            SmartPlay.saveAll(context, smartPlays);
            dialog.dismiss();
            onChanged.run();
        }));
        dialog.show();
    }

    private void fillRules(LinearLayout rulesView, SmartPlay smartPlay, List<Source> sources) {
        rulesView.removeAllViews();
        String[] orders = {context.getString(R.string.smartplay_newest),
            context.getString(R.string.smartplay_oldest), context.getString(R.string.smartplay_random)};
        List<String> counts = new ArrayList<>();
        for (int count : SmartPlay.COUNTS) {
            counts.add(context.getResources().getQuantityString(R.plurals.num_episodes, count, count));
        }
        for (int i = 0; i < smartPlay.rules.size(); i++) {
            final int position = i;
            SmartPlay.Rule rule = smartPlay.rules.get(i);

            LinearLayout header = new LinearLayout(context);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(context);
            title.setText(context.getString(i == 0 ? R.string.smartplay_start_with : R.string.smartplay_then_play,
                    i + 1));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            title.setAllCaps(true);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            header.addView(iconButton(R.drawable.ic_arrow_full_up, position > 0, v -> {
                Collections.swap(smartPlay.rules, position, position - 1);
                fillRules(rulesView, smartPlay, sources);
            }));
            header.addView(iconButton(R.drawable.ic_arrow_full_down, position < smartPlay.rules.size() - 1, v -> {
                Collections.swap(smartPlay.rules, position, position + 1);
                fillRules(rulesView, smartPlay, sources);
            }));
            header.addView(iconButton(R.drawable.ic_close, smartPlay.rules.size() > 1, v -> {
                smartPlay.rules.remove(position);
                fillRules(rulesView, smartPlay, sources);
            }));
            header.setPadding(0, dp(12), 0, 0);
            rulesView.addView(header);

            Spinner order = spinner(orders, rule.order, which -> rule.order = which);
            rulesView.addView(order);
            int countIndex = 0;
            for (int c = 0; c < SmartPlay.COUNTS.length; c++) {
                if (SmartPlay.COUNTS[c] == rule.count) {
                    countIndex = c;
                }
            }
            rulesView.addView(spinner(counts.toArray(new String[0]), countIndex,
                    which -> rule.count = SmartPlay.COUNTS[which]));
            int sourceIndex = 0;
            for (int s = 0; s < sources.size(); s++) {
                Source source = sources.get(s);
                if (rule.tag != null ? rule.tag.equals(source.tag)
                        : source.tag == null && source.feedId == rule.feedId) {
                    sourceIndex = s;
                }
            }
            Source initial = sources.get(sourceIndex);
            rule.tag = initial.tag;
            rule.feedId = initial.feedId;
            Spinner source = new Spinner(context);
            ArrayAdapter<Source> sourceAdapter = new ArrayAdapter<>(context,
                    android.R.layout.simple_spinner_item, sources);
            sourceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            source.setAdapter(sourceAdapter);
            source.setSelection(sourceIndex);
            source.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int which, long id) {
                    rule.tag = sources.get(which).tag;
                    rule.feedId = sources.get(which).feedId;
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                }
            });
            rulesView.addView(source);
        }
    }

    private interface OnSelected {
        void onSelected(int which);
    }

    private Spinner spinner(String[] entries, int selection, OnSelected listener) {
        Spinner spinner = new Spinner(context);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, entries);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selection);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int which, long id) {
                listener.onSelected(which);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        return spinner;
    }

    private ImageButton iconButton(int icon, boolean enabled, View.OnClickListener listener) {
        ImageButton button = new ImageButton(context);
        button.setImageResource(icon);
        TypedValue outValue = new TypedValue();
        context.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true);
        button.setBackgroundResource(outValue.resourceId);
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : 0.3f);
        button.setOnClickListener(listener);
        int size = dp(40);
        button.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return button;
    }

    private int dp(int value) {
        return (int) (value * context.getResources().getDisplayMetrics().density);
    }
}
