package circuitsim.view;

import circuitsim.controller.CircuitController;
import circuitsim.controller.CircuitController.CircuitType;
import circuitsim.logic.CircuitAnalyzer.AnalysisResult;
import circuitsim.logic.CircuitAnalyzer.ElementResult;
import circuitsim.model.*;
import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

/**
 * Simple JavaFX UI using basic layouts (VBox, HBox, GridPane, Buttons).
 */
public class CircuitView extends Application {

    private final CircuitController ctrl = new CircuitController();
    private final List<InputRow> inputRows = new ArrayList<>();

    private ComboBox<String> sourceType;
    private TextField voltageField, freqField;
    private Label freqLabel;

    private Button btnR, btnC, btnL;
    private VBox rowsBox;

    private HBox diagramBox;
    private Label inspectLabel;
    private GridPane resultGrid;
    private Label reqLabel;
    private AnalysisResult lastResult;

    @Override
    public void start(Stage stage) {
        // 1. Top tabs: Serial / Parallel
        ToggleGroup modeGroup = new ToggleGroup();
        ToggleButton serialBtn = new ToggleButton("Serial Circuit");
        ToggleButton parallelBtn = new ToggleButton("Parallel Circuit");
        serialBtn.setToggleGroup(modeGroup);
        parallelBtn.setToggleGroup(modeGroup);
        serialBtn.setSelected(true);
        modeGroup.selectedToggleProperty().addListener((o, oldT, newT) -> {
            if (newT == null) { oldT.setSelected(true); return; }
            ctrl.setCircuitType(newT == serialBtn ? CircuitType.SERIAL : CircuitType.PARALLEL);
            clearOutput();
            drawDiagram();
        });
        HBox topTabs = new HBox(8, serialBtn, parallelBtn);

        // 2. Voltage Source
        sourceType = new ComboBox<>();
        sourceType.getItems().addAll("DC", "AC");
        sourceType.setValue("DC");
        voltageField = new TextField("12");
        voltageField.setPrefWidth(70);
        freqLabel = new Label("Hz:");
        freqField = new TextField("50");
        freqField.setPrefWidth(70);
        setAcVisible(false);
        sourceType.setOnAction(e -> setAcVisible("AC".equals(sourceType.getValue())));
        HBox sourceBox = new HBox(8, new Label("Source:"), sourceType, new Label("V:"), voltageField, freqLabel, freqField);
        sourceBox.setAlignment(Pos.CENTER_LEFT);

        // 3. Add Element buttons (max 5)
        btnR = new Button("+ Resistor");
        btnC = new Button("+ Capacitor");
        btnL = new Button("+ Inductor");
        btnR.setOnAction(e -> addRow("Resistor", "100"));
        btnC.setOnAction(e -> addRow("Capacitor", "0.0001"));
        btnL.setOnAction(e -> addRow("Inductor", "0.01"));
        HBox addBox = new HBox(8, btnR, btnC, btnL);

        rowsBox = new VBox(5);
        Button submitBtn = new Button("Submit");
        submitBtn.setDefaultButton(true);
        submitBtn.setOnAction(e -> onSubmit());

        // 4. Diagram + Inspection + Analysis Table
        diagramBox = new HBox(12);
        diagramBox.setAlignment(Pos.CENTER);
        diagramBox.setPadding(new Insets(12));
        diagramBox.setStyle("-fx-border-color: #cccccc; -fx-background-color: white;");

        inspectLabel = new Label("Press Submit, then click an element in the diagram to see U and I.");
        resultGrid = new GridPane();
        resultGrid.setHgap(14);
        resultGrid.setVgap(6);
        resultGrid.setPadding(new Insets(8));
        resultGrid.setStyle("-fx-border-color: #cccccc; -fx-background-color: white;");
        reqLabel = new Label("Equivalent Resistance (Req): —");

        VBox root = new VBox(10,
            topTabs, new Separator(),
            sourceBox, addBox, rowsBox, submitBtn, new Separator(),
            new Label("Circuit Diagram (click an element to inspect):"), diagramBox, inspectLabel,
            new Label("Analysis Table:"), resultGrid, reqLabel
        );
        root.setPadding(new Insets(12));

        // Starter elements
        addRow("Resistor", "100");
        addRow("Resistor", "200");
        drawDiagram();

        stage.setTitle("Electrical Circuit Simulator");
        stage.setScene(new Scene(root, 800, 620));
        stage.show();
    }

    private void setAcVisible(boolean visible) {
        freqLabel.setVisible(visible);
        freqLabel.setManaged(visible);
        freqField.setVisible(visible);
        freqField.setManaged(visible);
    }

    private void addRow(String type, String defaultVal) {
        if (!ctrl.canAddElement()) return;
        double val = parseDouble(defaultVal, 100);
        Component c = switch (type) {
            case "Resistor"  -> ctrl.addResistor(val);
            case "Capacitor" -> ctrl.addCapacitor(val);
            case "Inductor"  -> ctrl.addInductor(val);
            default -> throw new IllegalArgumentException();
        };

        TextField tf = new TextField(defaultVal);
        tf.setPrefWidth(80);
        Button del = new Button("✕");
        HBox row = new HBox(8, new Label(c.getId() + " (" + type + "):"), tf, new Label(unitOf(c)), del);
        row.setAlignment(Pos.CENTER_LEFT);

        InputRow ir = new InputRow(c, tf, row);
        del.setOnAction(e -> {
            ctrl.removeElement(c);
            inputRows.remove(ir);
            rowsBox.getChildren().remove(row);
            updateButtons();
            clearOutput();
            drawDiagram();
        });

        inputRows.add(ir);
        rowsBox.getChildren().add(row);
        updateButtons();
        drawDiagram();
    }

    private void updateButtons() {
        boolean ok = ctrl.canAddElement();
        btnR.setDisable(!ok);
        btnC.setDisable(!ok);
        btnL.setDisable(!ok);
    }

    private void onSubmit() {
        try {
            double v = Double.parseDouble(voltageField.getText().trim());
            if ("DC".equals(sourceType.getValue())) ctrl.setDCSource(v);
            else ctrl.setACSource(v, Double.parseDouble(freqField.getText().trim()));

            for (InputRow ir : inputRows) {
                double val = Double.parseDouble(ir.field().getText().trim());
                if (ir.comp() instanceof Resistor r) r.setResistance(val);
                else if (ir.comp() instanceof Capacitor cap) cap.setCapacitance(val);
                else if (ir.comp() instanceof Inductor ind) ind.setInductance(val);
            }
        } catch (NumberFormatException ex) {
            showAlert("Invalid Input", "Please enter valid numbers in all fields.");
            return;
        }

        AnalysisResult res = ctrl.analyze();
        if (!res.isOk()) {
            clearOutput();
            drawDiagram();
            showAlert(res.isShortCircuit() ? "Short Circuit Detected" : "Error", res.getError());
            return;
        }

        lastResult = res;
        drawDiagram();
        fillResultGrid(res);
        reqLabel.setText("Equivalent Resistance (Req): "
            + (res.isOpenEquivalent() ? "∞ Ω (Open circuit)" : fmt(res.getEquivalentResistance()) + " Ω"));
    }

    private void drawDiagram() {
        diagramBox.getChildren().clear();
        VoltageSource vs = ctrl.getSource();
        String srcText = vs.isDC()
            ? String.format("DC %.4g V", vs.getVoltage())
            : String.format("AC %.4g V, %.4g Hz", vs.getVoltage(), vs.getFrequency());
        Label srcLbl = new Label("[" + srcText + "]");
        srcLbl.setStyle("-fx-border-color: crimson; -fx-padding: 6 10;");

        if (ctrl.getCircuitType() == CircuitType.SERIAL) {
            // Top branch: elements in a row; Bottom branch: source
            HBox topBranch = new HBox(6);
            topBranch.setAlignment(Pos.CENTER);
            for (Component c : ctrl.getElements()) {
                topBranch.getChildren().addAll(new Label("──"), elementButton(c));
            }
            if (!ctrl.getElements().isEmpty()) topBranch.getChildren().add(new Label("──"));

            VBox serialLayout = new VBox(10, topBranch, new Separator(), srcLbl);
            serialLayout.setAlignment(Pos.CENTER);
            diagramBox.getChildren().add(serialLayout);
        } else {
            // Left: source; Right: one vertical branch per element
            diagramBox.getChildren().add(srcLbl);
            for (Component c : ctrl.getElements()) {
                VBox branch = new VBox(4, new Separator(Orientation.VERTICAL), elementButton(c), new Separator(Orientation.VERTICAL));
                branch.setAlignment(Pos.CENTER);
                diagramBox.getChildren().add(branch);
            }
        }
    }

    private Button elementButton(Component c) {
        Button btn = new Button(c.getId() + "\n" + valueText(c));
        btn.setOnAction(e -> {
            if (lastResult == null || !lastResult.isOk()) {
                inspectLabel.setText(c.getId() + " (" + valueText(c) + ") — press Submit first.");
                return;
            }
            lastResult.getElementResults().stream()
                .filter(er -> er.element() == c)
                .findFirst()
                .ifPresent(er -> inspectLabel.setText(String.format(
                    "%s:  U = %s V  |  I = %s A  |  R = %s Ω",
                    c.getId(), fmt(er.voltage()), fmt(er.current()),
                    er.openCircuit() ? "∞" : fmt(er.impedance())
                )));
        });
        return btn;
    }

    private void fillResultGrid(AnalysisResult res) {
        resultGrid.getChildren().clear();
        List<ElementResult> list = res.getElementResults();

        resultGrid.add(new Label(""), 0, 0);
        resultGrid.add(new Label("U (Voltage)"), 0, 1);
        resultGrid.add(new Label("I (Current)"), 0, 2);
        resultGrid.add(new Label("R (Resistance)"), 0, 3);

        for (int i = 0; i < list.size(); i++) {
            ElementResult er = list.get(i);
            resultGrid.add(new Label(er.element().getId()), i + 1, 0);
            resultGrid.add(new Label(fmt(er.voltage())), i + 1, 1);
            resultGrid.add(new Label(fmt(er.current())), i + 1, 2);
            resultGrid.add(new Label(er.openCircuit() ? "∞" : fmt(er.impedance())), i + 1, 3);
        }

        int uCol = list.size() + 1;
        resultGrid.add(new Label("Unit"), uCol, 0);
        resultGrid.add(new Label("V"), uCol, 1);
        resultGrid.add(new Label("A"), uCol, 2);
        resultGrid.add(new Label("Ω"), uCol, 3);
    }

    private void clearOutput() {
        lastResult = null;
        resultGrid.getChildren().clear();
        reqLabel.setText("Equivalent Resistance (Req): —");
        inspectLabel.setText("Press Submit, then click an element in the diagram to see U and I.");
    }

    private static String unitOf(Component c) {
        if (c instanceof Resistor) return "Ω";
        if (c instanceof Capacitor) return "F";
        return "H";
    }

    private static String valueText(Component c) {
        if (c instanceof Resistor r) return String.format("%.4g Ω", r.getResistance());
        if (c instanceof Capacitor cap) return String.format("%.4g F", cap.getCapacitance());
        if (c instanceof Inductor ind) return String.format("%.4g H", ind.getInductance());
        return "";
    }

    private static String fmt(Complex c) {
        if (c == null) return "—";
        double re = Math.abs(c.real()) < 1e-12 ? 0.0 : c.real();
        double im = Math.abs(c.imag()) < 1e-12 ? 0.0 : c.imag();
        if (im == 0.0) return String.format("%.4g", re);
        if (re == 0.0) return String.format("%.4gi", im);
        return String.format("%.4g %s %.4gi", re, im < 0 ? "-" : "+", Math.abs(im));
    }

    private static double parseDouble(String s, double def) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return def; }
    }

    private void showAlert(String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.ERROR, msg);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    private record InputRow(Component comp, TextField field, HBox box) {}
}
