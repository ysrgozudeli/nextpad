package com.maislog.nextpad;

import com.maislog.nextpad.core.importer.NotepadPlusPlusSession;
import com.maislog.nextpad.ui.dialog.AppDialog;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * File > Import Notepad++ Session: a checklist of Notepad++'s tabs (name, date, size, first line), grouped by the
 * year they were last changed; a year's header selects or clears the whole year.
 */
final class NotepadPlusPlusImportDialog {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZONE);

    private NotepadPlusPlusImportDialog() {
    }

    private record Row(NotepadPlusPlusSession.Tab tab, String preview, int year, BooleanProperty selected) {
        String searchText() {
            return (tab.name() + " " + (tab.file() == null ? "" : tab.file()) + " " + preview).toLowerCase(Locale.ROOT);
        }
    }

    /** A line of the list: a year's header (row == null) or a tab. */
    private record Item(int year, Row row) {
        boolean header() {
            return row == null;
        }
    }

    /** The tabs the user picked, in Notepad++'s order; empty if cancelled. */
    static List<NotepadPlusPlusSession.Tab> choose(Window owner, List<NotepadPlusPlusSession.Tab> tabs) {
        List<Row> rows = tabs.stream().map(t -> new Row(t, preview(t),
                Instant.ofEpochMilli(t.modified()).atZone(ZONE).getYear(), new SimpleBooleanProperty(false))).toList();

        // Newest year first; newest tab first within a year.
        Map<Integer, List<Row>> byYear = new TreeMap<>(Comparator.reverseOrder());
        rows.forEach(r -> byYear.computeIfAbsent(r.year(), y -> new ArrayList<>()).add(r));
        ObservableList<Item> items = FXCollections.observableArrayList();
        byYear.forEach((year, yearRows) -> {
            items.add(new Item(year, null));
            yearRows.stream().sorted(Comparator.comparingLong((Row r) -> r.tab().modified()).reversed())
                    .forEach(r -> items.add(new Item(year, r)));
        });

        Predicate<Row>[] query = new Predicate[] {r -> true};
        boolean[] filtering = {false};
        java.util.Set<Integer> expanded = new java.util.HashSet<>(); // years start folded: a short list of years
        FilteredList<Item> shown = new FilteredList<>(items);
        Runnable refilter = () -> shown.setPredicate(item -> item.header()
                ? byYear.get(item.year()).stream().anyMatch(query[0])
                : (filtering[0] || expanded.contains(item.year())) && query[0].test(item.row()));

        Runnable[] refilterRef = {refilter};
        refilter.run();
        ListView<Item> list = new ListView<>(shown);
        list.setPrefSize(820, 440);
        list.setCellFactory(v -> new ListCell<>() {
            private final CheckBox box = new CheckBox();
            private final Label name = new Label();
            private final Label meta = new Label();
            private final Label first = new Label();
            private final VBox text = new VBox(1, new HBox(8, name, meta), first);
            private final HBox cell = new HBox(8, box, text);
            private Row bound;

            {
                first.setStyle("-fx-text-fill: #4b5563; -fx-font-family: 'JetBrains Mono', Consolas, monospace; -fx-font-size: 11px;");
                cell.setAlignment(Pos.CENTER_LEFT);
                text.setOnMouseClicked(e -> { // clicking a year opens or folds it
                    Item item = getItem();
                    if (item != null && item.header() && !expanded.remove(item.year())) {
                        expanded.add(item.year());
                    }
                    if (item != null && item.header()) {
                        refilterRef[0].run();
                    }
                });
                box.setOnAction(e -> {
                    Item item = getItem();
                    if (item != null && item.header()) { // a year: select its visible tabs (not large ones), or clear them
                        boolean select = box.isSelected();
                        visibleRows(item.year()).forEach(r -> r.selected().set(select && !r.tab().large()));
                    }
                });
            }

            private List<Row> visibleRows(int year) {
                return byYear.get(year).stream().filter(query[0]).toList();
            }

            @Override
            protected void updateItem(Item item, boolean empty) {
                super.updateItem(item, empty);
                if (bound != null) {
                    box.selectedProperty().unbindBidirectional(bound.selected());
                    bound = null;
                }
                if (empty || item == null) {
                    setGraphic(null);
                    return;
                }
                if (item.header()) {
                    List<Row> yearRows = visibleRows(item.year());
                    long picked = yearRows.stream().filter(r -> r.selected().get()).count();
                    box.setIndeterminate(picked > 0 && picked < yearRows.size());
                    box.setSelected(picked > 0 && picked == yearRows.size());
                    boolean open = filtering[0] || expanded.contains(item.year());
                    name.setText((open ? "▾ " : "▸ ") + item.year());
                    name.setStyle("-fx-font-weight: bold; -fx-font-size: 14px; -fx-text-fill: #111827;"); // readable when highlighted
                    long unsaved = yearRows.stream().filter(r -> r.tab().unsaved()).count();
                    meta.setText(yearRows.size() + (yearRows.size() == 1 ? " tab · " : " tabs · ") + unsaved + " unsaved" + (picked > 0 ? " · " + picked + " selected" : ""));
                    meta.setStyle("-fx-text-fill: #374151; -fx-font-size: 12px;");
                    first.setVisible(false);
                    first.setManaged(false);
                    cell.setPadding(new Insets(4, 0, 2, 0));
                    setStyle("-fx-background-color: #eef1f5;");
                } else {
                    Row row = item.row();
                    box.setIndeterminate(false);
                    bound = row;
                    box.selectedProperty().bindBidirectional(row.selected());
                    NotepadPlusPlusSession.Tab t = row.tab();
                    name.setText(t.name());
                    name.setStyle("-fx-font-weight: bold;");
                    String where = t.file() == null ? "unsaved, untitled"
                            : t.unsaved() ? "unsaved changes · " + t.file() : t.file().toString();
                    meta.setText(where + " · " + DATE.format(Instant.ofEpochMilli(t.modified())) + " · " + size(t.size())
                            + (t.large() ? " · large" : ""));
                    meta.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 11px;");
                    first.setText(row.preview());
                    first.setVisible(true);
                    first.setManaged(true);
                    cell.setPadding(new Insets(0, 0, 0, 22)); // tabs sit under their year
                    setStyle(null);
                }
                setGraphic(cell);
            }
        });

        TextField filter = new TextField();
        filter.setPromptText("Filter by name, path or first line");
        filter.textProperty().addListener((o, a, text) -> {
            String q = text.strip().toLowerCase(Locale.ROOT);
            query[0] = q.isEmpty() ? r -> true : r -> r.searchText().contains(q);
            filtering[0] = !q.isEmpty(); // while filtering, every year shows its matches
            refilter.run();
        });
        HBox.setHgrow(filter, Priority.ALWAYS);

        Label count = new Label();
        Runnable recount = () -> {
            count.setText(rows.stream().filter(r -> r.selected().get()).count() + " of " + rows.size() + " selected");
            list.refresh(); // year headers show how many of their tabs are picked
        };
        rows.forEach(r -> r.selected().addListener((o, a, b) -> recount.run()));
        recount.run();

        // The links act on the tabs the filter matches (in folded years too).
        List<Row> visible = new ArrayList<>();
        Runnable collect = () -> {
            visible.clear();
            rows.stream().filter(query[0]).forEach(visible::add);
        };
        Hyperlink all = new Hyperlink("All");
        all.setOnAction(e -> {
            collect.run();
            visible.forEach(r -> r.selected().set(!r.tab().large()));
        });
        Hyperlink unsaved = new Hyperlink("Unsaved only");
        unsaved.setOnAction(e -> {
            collect.run();
            visible.forEach(r -> r.selected().set(r.tab().unsaved() && !r.tab().large()));
        });
        Hyperlink none = new Hyperlink("None");
        none.setOnAction(e -> {
            collect.run();
            visible.forEach(r -> r.selected().set(false));
        });
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox tools = new HBox(6, new Label("Select:"), all, unsaved, none, gap, count);
        tools.setAlignment(Pos.CENTER_LEFT);

        Label note = new Label("Grouped by the year each tab was last changed: click a year to open it, tick it to take all of it. "
                + "Unsaved tabs come over as unsaved NextPad tabs; Notepad++'s own files are not changed. "
                + "Files over " + size(NotepadPlusPlusSession.LARGE_FILE_BYTES) + " are only taken when ticked one by one.");
        note.setWrapText(true);
        note.setStyle("-fx-text-fill: #6b7280; -fx-font-size: 12px;");

        VBox content = new VBox(8, new HBox(filter), tools, list, note);
        content.getProperties().put(AppDialog.WIDTH_PROPERTY, 880);
        String choice = AppDialog.show(owner, AppDialog.Kind.INFO, null, "Import Notepad++ Session",
                tabs.size() + " tabs found. Choose the ones to open in NextPad.", content,
                List.of(new AppDialog.Choice("cancel", "Cancel", AppDialog.ButtonStyle.SECONDARY),
                        new AppDialog.Choice("import", "Import", AppDialog.ButtonStyle.PRIMARY)),
                "import", "cancel");
        if (!"import".equals(choice)) {
            return List.of();
        }
        return rows.stream().filter(r -> r.selected().get()).map(Row::tab).toList();
    }

    /** The first line of a tab's text, read from its first 4 KB. */
    private static String preview(NotepadPlusPlusSession.Tab tab) {
        try (InputStream in = Files.newInputStream(tab.source())) {
            return NotepadPlusPlusSession.firstLine(NotepadPlusPlusSession.decode(in.readNBytes(4096)), 110);
        } catch (IOException e) {
            return "";
        }
    }

    private static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return (bytes / 1024) + " KB";
        }
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }
}
