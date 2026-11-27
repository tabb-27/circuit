package circuitsim.view;

import circuitsim.controller.CircuitController;
import circuitsim.controller.CircuitController.AnalysisSummary;
import circuitsim.controller.CircuitController.CircuitType;
import circuitsim.controller.CircuitController.ElementInfo;
import circuitsim.controller.CircuitController.ElementResultInfo;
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
 * Pure JavaFX View: communicates only with CircuitController and has
 * no direct dependency on model or logic classes.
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
    private AnalysisSummary lastSummary;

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
        ElementInfo info = ctrl.addElement(type, parseDouble(defaultVal, 100));

        TextField tf = new TextField(defaultVal);
        tf.setPrefWidth(80);
        Button del = new Button("✕");
        HBox row = new HBox(8, new Label(info.id() + " (" + info.type() + "):"), tf, new Label(info.unit()), del);
        row.setAlignment(Pos.CENTER_LEFT);

        InputRow ir = new InputRow(info.id(), tf);
        del.setOnAction(e -> {
            ctrl.removeElement(info.id());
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
                ctrl.updateElementValue(ir.id(), val);
            }
        } catch (NumberFormatException ex) {
            showAlert("Invalid Input", "Please enter valid numbers in all fields.");
            return;
        }

        AnalysisSummary summary = ctrl.analyze();
        if (!summary.ok()) {
            clearOutput();
            drawDiagram();
            showAlert(summary.shortCircuit() ? "Short Circuit Detected" : "Error", summary.error());
            return;
        }

        lastSummary = summary;
        drawDiagram();
        fillResultGrid(summary);
        reqLabel.setText("Equivalent Resistance (Req): " + summary.reqText());
    }

    private void drawDiagram() {
        diagramBox.getChildren().clear();
        Label srcLbl = new Label("[" + ctrl.getSourceLabel() + "]");
        srcLbl.setStyle("-fx-border-color: crimson; -fx-padding: 6 10;");

        List<ElementInfo> infos = ctrl.getElementInfos();
        if (ctrl.getCircuitType() == CircuitType.SERIAL) {
            HBox topBranch = new HBox(6);
            topBranch.setAlignment(Pos.CENTER);
            for (ElementInfo info : infos) {
                topBranch.getChildren().addAll(new Label("──"), elementButton(info));
            }
            if (!infos.isEmpty()) topBranch.getChildren().add(new Label("──"));

            VBox serialLayout = new VBox(10, topBranch, new Separator(), srcLbl);
            serialLayout.setAlignment(Pos.CENTER);
            diagramBox.getChildren().add(serialLayout);
        } else {
            diagramBox.getChildren().add(srcLbl);
            for (ElementInfo info : infos) {
                VBox branch = new VBox(4, new Separator(Orientation.VERTICAL), elementButton(info), new Separator(Orientation.VERTICAL));
                branch.setAlignment(Pos.CENTER);
                diagramBox.getChildren().add(branch);
            }
        }
    }

    private Button elementButton(ElementInfo info) {
        Button btn = new Button(info.id() + "\n" + info.valueText());
        btn.setOnAction(e -> {
            if (lastSummary == null || !lastSummary.ok()) {
                inspectLabel.setText(info.id() + " (" + info.valueText() + ") — press Submit first.");
                return;
            }
            lastSummary.results().stream()
                .filter(er -> er.id().equals(info.id()))
                .findFirst()
                .ifPresent(er -> inspectLabel.setText(String.format(
                    "%s:  U = %s V  |  I = %s A  |  R = %s Ω",
                    er.id(), er.voltage(), er.current(), er.resistance()
                )));
        });
        return btn;
    }

    private void fillResultGrid(AnalysisSummary summary) {
        resultGrid.getChildren().clear();
        List<ElementResultInfo> list = summary.results();

        resultGrid.add(new Label(""), 0, 0);
        resultGrid.add(new Label("U (Voltage)"), 0, 1);
        resultGrid.add(new Label("I (Current)"), 0, 2);
        resultGrid.add(new Label("R (Resistance)"), 0, 3);

        for (int i = 0; i < list.size(); i++) {
            ElementResultInfo er = list.get(i);
            resultGrid.add(new Label(er.id()), i + 1, 0);
            resultGrid.add(new Label(er.voltage()), i + 1, 1);
            resultGrid.add(new Label(er.current()), i + 1, 2);
            resultGrid.add(new Label(er.resistance()), i + 1, 3);
        }

        int uCol = list.size() + 1;
        resultGrid.add(new Label("Unit"), uCol, 0);
        resultGrid.add(new Label("V"), uCol, 1);
        resultGrid.add(new Label("A"), uCol, 2);
        resultGrid.add(new Label("Ω"), uCol, 3);
    }

    private void clearOutput() {
        lastSummary = null;
        resultGrid.getChildren().clear();
        reqLabel.setText("Equivalent Resistance (Req): —");
        inspectLabel.setText("Press Submit, then click an element in the diagram to see U and I.");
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

    private record InputRow(String id, TextField field) {}
}
