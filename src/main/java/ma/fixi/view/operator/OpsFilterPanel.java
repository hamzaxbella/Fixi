package ma.fixi.view.operator;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import ma.fixi.model.ClientType;
import ma.fixi.model.RequestStatus;
import ma.fixi.model.Urgency;
import ma.fixi.view.component.Ui;

/**
 * Formulaire des filtres avancés. Il modifie une copie du filtre : rien ne change à l'écran
 * tant que l'utilisateur n'a pas cliqué « Appliquer ». Le nombre de résultats est mis à jour en direct.
 */
public class OpsFilterPanel extends VBox {

    private final OpsFilter working;
    private final Label resultCount = new Label();
    private final Runnable refresh;
    private final java.util.List<Runnable> resetters = new java.util.ArrayList<>();

    public OpsFilterPanel(OpsFilter source, Consumer<OpsFilter> onApply, boolean compact) {
        super(0);
        this.working = source.copy();
        getStyleClass().add("filter-panel");
        this.refresh = this::updateCount;
        VBox fields = new VBox(18);
        fields.getStyleClass().add("filter-fields");
        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(fields);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().add(scroll);
        var target = fields.getChildren();

        target.add(section("Période", periodControls(compact)));
        target.add(section("Recherche", searchField()));
        target.add(section("Villes", chips(OpsDataset.CITIES, working.getCities(), s -> s)));
        target.add(section("Métiers", chips(OpsDataset.TRADES, working.getTrades(), s -> s)));
        target.add(section("Statut", chips(List.of(RequestStatus.values()), working.getStatuses(),
                RequestStatus::getLabel)));
        HBox twoCols = new HBox(16,
                section("Urgence", chips(List.of(Urgency.values()), working.getUrgencies(), Urgency::getLabel)),
                section("Type de client", chips(List.of(ClientType.values()), working.getClientTypes(),
                        ClientType::getLabel)));
        target.add(compact ? twoCols : new VBox(18, twoCols.getChildren().toArray(Node[]::new)));
        target.add(section("Montant du devis accepté (MAD)", amountFields()));
        target.add(section("Note client minimale", ratingControls()));
        CheckBox verified = new CheckBox("Artisans vérifiés uniquement");
        verified.setSelected(working.isVerifiedOnly());
        verified.selectedProperty().addListener((o, a, b) -> {
            working.setVerifiedOnly(b);
            refresh.run();
        });
        resetters.add(() -> verified.setSelected(false));
        target.add(verified);

        Button apply = Ui.button("Appliquer les filtres", "btn-primary", "fth-check");
        apply.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(apply, Priority.ALWAYS);
        apply.setOnAction(e -> onApply.accept(working.copy()));
        Button reset = Ui.button("Réinitialiser", "btn-ghost", "fth-rotate-ccw");
        reset.setOnAction(e -> {
            working.clearCriteria();
            resetters.forEach(Runnable::run);
            refresh.run();
        });
        resultCount.getStyleClass().add("filter-result-count");
        reset.setMaxWidth(compact ? Region.USE_PREF_SIZE : Double.MAX_VALUE);
        javafx.scene.layout.Pane buttons = compact ? new HBox(10, apply, reset) : new VBox(8, apply, reset);
        VBox footer = new VBox(10, resultCount, buttons);
        footer.getStyleClass().add("filter-footer");
        getChildren().add(footer);
        updateCount();
    }

    /** Filtre en cours d'édition (pour les tests et les captures). */
    public OpsFilter working() {
        return working;
    }

    private void updateCount() {
        LocalDate today = OpsState.today();
        long n = OpsState.records().stream()
                .filter(r -> working.inPeriod(r, today) && working.matchesCriteria(r)).count();
        resultCount.setText(OpsFormat.count(n) + (n > 1 ? " interventions correspondent" : " intervention correspond"));
    }

    private VBox section(String title, Node content) {
        Label l = Ui.label(title, "filter-section-title");
        VBox box = new VBox(9, l, content);
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private Node periodControls(boolean wide) {
        HBox seg = new HBox();
        seg.getStyleClass().add("segmented");
        ToggleGroup group = new ToggleGroup();
        DatePicker from = new DatePicker(working.start(OpsState.today()));
        DatePicker to = new DatePicker(working.end(OpsState.today()));
        for (OpsFilter.Period p : OpsFilter.Period.values()) {
            if (p == OpsFilter.Period.CUSTOM) continue;
            ToggleButton t = new ToggleButton(wide ? p.getLabel() : shortLabel(p));
            t.setToggleGroup(group);
            t.setSelected(working.getPeriod() == p);
            t.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(t, Priority.ALWAYS);
            t.setOnAction(e -> {
                if (!t.isSelected()) {
                    t.setSelected(true);
                    return;
                }
                working.setPeriod(p);
                from.setValue(working.start(OpsState.today()));
                to.setValue(working.end(OpsState.today()));
                refresh.run();
            });
            seg.getChildren().add(t);
        }
        Runnable custom = () -> {
            LocalDate f = from.getValue();
            LocalDate tt = to.getValue();
            if (f == null || tt == null) return;
            boolean same = working.getPeriod() != OpsFilter.Period.CUSTOM
                    && f.equals(working.start(OpsState.today())) && tt.equals(working.end(OpsState.today()));
            if (same) return;
            working.setCustomRange(f, tt);
            group.selectToggle(null);
            refresh.run();
        };
        from.valueProperty().addListener((o, a, b) -> custom.run());
        to.valueProperty().addListener((o, a, b) -> custom.run());
        from.setPromptText("Du");
        to.setPromptText("Au");
        from.setMaxWidth(Double.MAX_VALUE);
        to.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(from, Priority.ALWAYS);
        HBox.setHgrow(to, Priority.ALWAYS);
        Label arrow = new Label("→");
        arrow.getStyleClass().add("text-subtle");
        if (wide) {
            HBox dates = new HBox(8, from, arrow, to);
            dates.setAlignment(Pos.CENTER_LEFT);
            return new VBox(10, seg, dates);
        }
        return new VBox(8, seg, labeled("Du", from), labeled("Au", to));
    }

    private static HBox labeled(String text, Node field) {
        Label l = new Label(text);
        l.getStyleClass().add("text-subtle");
        l.setMinWidth(24);
        HBox.setHgrow(field, Priority.ALWAYS);
        HBox row = new HBox(8, l, field);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Libellés courts pour le panneau étroit. */
    private static String shortLabel(OpsFilter.Period p) {
        return switch (p) {
            case LAST_7 -> "7 j";
            case LAST_30 -> "30 j";
            case LAST_90 -> "90 j";
            case LAST_365 -> "1 an";
            case CUSTOM -> "…";
        };
    }

    private Node searchField() {
        TextField field = new TextField(working.getQuery());
        field.setPromptText("Référence, artisan ou client…");
        field.getStyleClass().add("field-with-icon");
        field.textProperty().addListener((o, a, b) -> {
            working.setQuery(b);
            refresh.run();
        });
        resetters.add(field::clear);
        var icon = Ui.icon("fth-search", 16, "icon-muted");
        icon.setMouseTransparent(true);
        StackPane box = new StackPane(field, icon);
        StackPane.setAlignment(icon, Pos.CENTER_LEFT);
        StackPane.setMargin(icon, new javafx.geometry.Insets(0, 0, 0, 15));
        return box;
    }

    private <T> FlowPane chips(Collection<T> values, java.util.Set<T> selected, Function<T, String> label) {
        FlowPane flow = new FlowPane(7, 7);
        for (T v : values) {
            ToggleButton chip = new ToggleButton(label.apply(v));
            chip.getStyleClass().add("filter-chip");
            chip.setSelected(selected.contains(v));
            chip.selectedProperty().addListener((o, a, on) -> {
                if (on) selected.add(v);
                else selected.remove(v);
                refresh.run();
            });
            resetters.add(() -> chip.setSelected(false));
            flow.getChildren().add(chip);
        }
        return flow;
    }

    private Node amountFields() {
        TextField min = amountField("Min.", working.getMinAmount(), working::setMinAmount);
        TextField max = amountField("Max.", working.getMaxAmount(), working::setMaxAmount);
        Label dash = new Label("–");
        dash.getStyleClass().add("text-subtle");
        HBox box = new HBox(8, min, dash, max);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private TextField amountField(String prompt, Double value, Consumer<Double> setter) {
        TextField f = new TextField(value == null ? "" : String.valueOf(value.longValue()));
        f.setPromptText(prompt);
        HBox.setHgrow(f, Priority.ALWAYS);
        f.setMaxWidth(Double.MAX_VALUE);
        f.textProperty().addListener((o, a, b) -> {
            String digits = b.replaceAll("[^0-9]", "");
            if (!digits.equals(b)) {
                f.setText(digits);
                return;
            }
            setter.accept(digits.isEmpty() ? null : Double.valueOf(digits));
            refresh.run();
        });
        resetters.add(f::clear);
        return f;
    }

    private Node ratingControls() {
        HBox seg = new HBox();
        seg.getStyleClass().add("segmented");
        ToggleGroup group = new ToggleGroup();
        int[] options = {0, 3, 4, 5};
        for (int r : options) {
            ToggleButton t = new ToggleButton(r == 0 ? "Toutes" : r == 5 ? "5 ★" : r + " ★ et +");
            t.setToggleGroup(group);
            t.setSelected(working.getMinRating() == r);
            t.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(t, Priority.ALWAYS);
            t.setOnAction(e -> {
                if (!t.isSelected()) {
                    t.setSelected(true);
                    return;
                }
                working.setMinRating(r);
                refresh.run();
            });
            if (r == 0) resetters.add(() -> t.setSelected(true));
            seg.getChildren().add(t);
        }
        return seg;
    }
}
