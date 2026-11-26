package circuitsim.view;

import circuitsim.controller.CircuitController;
import circuitsim.controller.CircuitController.AnalysisResult;
import circuitsim.controller.CircuitController.CircuitType;
import circuitsim.controller.CircuitController.ElementResult;
import circuitsim.model.*;
import javafx.application.Application;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.util.*;

/**
 * JavaFX UI matching the Electrical Circuit Simulator requirements:
 * - Serial / Parallel tabs
 * - Single DC or AC voltage source
 * - Add Resistor / Capacitor / Inductor buttons (max 5 elements, R1/C2/L3 naming)
 * - Submit -> Schematic diagram (click-to-inspect) + U/I/R analysis table + Req
 * - Short-circuit alert identifying the faulty element
 */
public class CircuitView extends Application {

    private final CircuitController ctrl = new CircuitController();

    // Input rows
    private final List<InputRow> inputRows = new ArrayList<>();
    private VBox elementRowsBox;
    private Button btnAddR, btnAddC, btnAddL;
    private Label elementCountLabel;

    // Source controls
    private ComboBox<String> sourceTypeCombo;
    private TextField sourceVoltageField;
    private TextField sourceFreqField;
    private Label freqLabel;

    // Diagram + inspection
    private Canvas canvas;
    private GraphicsContext gc;
    private final List<HitBox> hitBoxes = new ArrayList<>();
    private String selectedElementId = null;
    private Label inspectLabel;

    // Results
    private TableView<String[]> analysisTable;
    private Label reqLabel;
    private Label statusLabel;
    private AnalysisResult lastResult = null;

    // --------------------------------------------------------- lifecycle

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane();
        root.setTop(buildTopNav());
        root.setCenter(buildMainSplit());
        root.setBottom(buildStatusBar());

        Scene scene = new Scene(root, 960, 620);
        stage.setTitle("Electrical Circuit Simulator");
        stage.setMinWidth(720);
        stage.setMinHeight(480);
        stage.setResizable(true);
        stage.setScene(scene);
        stage.show();

        // Start with 2 sample elements so the user sees how rows work
        addElementRow("Resistor", "100");
        addElementRow("Resistor", "200");
        redrawCanvas();
    }

    // --------------------------------------------------------- top tabs

    private Node buildTopNav() {
        ToggleGroup group = new ToggleGroup();
        ToggleButton serialBtn = new ToggleButton("Serial Circuit");
        ToggleButton parallelBtn = new ToggleButton("Parallel Circuit");
        serialBtn.setToggleGroup(group);
        parallelBtn.setToggleGroup(group);
        serialBtn.setSelected(true);

        String activeStyle = "-fx-background-color: #1976D2; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 6 18;";
        String idleStyle   = "-fx-background-color: #e0e0e0; -fx-text-fill: #222222; -fx-padding: 6 18;";
        serialBtn.setStyle(activeStyle);
        parallelBtn.setStyle(idleStyle);

        group.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null) {
                oldT.setSelected(true);
                return;
            }
            boolean isSerial = (newT == serialBtn);
            ctrl.setCircuitType(isSerial ? CircuitType.SERIAL : CircuitType.PARALLEL);
            serialBtn.setStyle(isSerial ? activeStyle : idleStyle);
            parallelBtn.setStyle(isSerial ? idleStyle : activeStyle);

            lastResult = null;
            selectedElementId = null;
            inspectLabel.setText("Click an element on the diagram after Submit to inspect U and I.");
            analysisTable.getColumns().clear();
            analysisTable.getItems().clear();
            reqLabel.setText("Equivalent Resistance (Req): —");
            redrawCanvas();
            setStatus("Switched to " + (isSerial ? "Serial Circuit" : "Parallel Circuit") + ".");
        });

        HBox nav = new HBox(6, serialBtn, parallelBtn);
        nav.setPadding(new Insets(8, 12, 8, 12));
        nav.setAlignment(Pos.CENTER_LEFT);
        nav.setStyle("-fx-background-color: #f4f4f4; -fx-border-color: #cccccc; -fx-border-width: 0 0 1 0;");
        return nav;
    }

    // --------------------------------------------------------- main layout

    private Node buildMainSplit() {
        SplitPane split = new SplitPane();
        split.setOrientation(Orientation.HORIZONTAL);
        split.getItems().addAll(buildBuilderPane(), buildOutputPane());
        split.setDividerPositions(0.36);
        return split;
    }

    private Node buildBuilderPane() {
        // --- Voltage Source section
        Label srcHeader = new Label("Voltage Source");
        srcHeader.setFont(Font.font("SansSerif", FontWeight.BOLD, 13));

        sourceTypeCombo = new ComboBox<>();
        sourceTypeCombo.getItems().addAll("DC", "AC");
        sourceTypeCombo.setValue("DC");

        sourceVoltageField = new TextField("12");
        sourceVoltageField.setPrefWidth(75);
        sourceVoltageField.setPromptText("V");

        freqLabel = new Label("Frequency (Hz):");
        sourceFreqField = new TextField("50");
        sourceFreqField.setPrefWidth(75);
        sourceFreqField.setPromptText("Hz");

        setAcFieldsVisible(false);
        sourceTypeCombo.setOnAction(e -> setAcFieldsVisible("AC".equals(sourceTypeCombo.getValue())));

        FlowPane srcRow = new FlowPane(8, 6,
            sourceTypeCombo,
            new Label("Voltage (V):"), sourceVoltageField,
            freqLabel, sourceFreqField
        );
        srcRow.setAlignment(Pos.CENTER_LEFT);

        // --- Elements section
        Label elemHeader = new Label("Circuit Elements (max " + CircuitController.MAX_ELEMENTS + ")");
        elemHeader.setFont(Font.font("SansSerif", FontWeight.BOLD, 13));

        btnAddR = new Button("+ Add Resistor");
        btnAddC = new Button("+ Add Capacitor");
        btnAddL = new Button("+ Add Inductor");

        btnAddR.setOnAction(e -> addElementRow("Resistor", "100"));
        btnAddC.setOnAction(e -> addElementRow("Capacitor", "0.0001"));
        btnAddL.setOnAction(e -> addElementRow("Inductor", "0.01"));

        FlowPane addBtns = new FlowPane(6, 6, btnAddR, btnAddC, btnAddL);

        elementCountLabel = new Label("Elements: 0 / " + CircuitController.MAX_ELEMENTS);
        elementCountLabel.setStyle("-fx-text-fill: #555555;");

        elementRowsBox = new VBox(6);
        elementRowsBox.setPadding(new Insets(4, 0, 4, 0));

        ScrollPane rowsScroll = new ScrollPane(elementRowsBox);
        rowsScroll.setFitToWidth(true);
        rowsScroll.setMinHeight(80);
        rowsScroll.setStyle("-fx-background-color: transparent;");
        VBox.setVgrow(rowsScroll, Priority.ALWAYS);

        // --- Submit / Clear
        Button submitBtn = new Button("Submit");
        submitBtn.setDefaultButton(true);
        submitBtn.setStyle("-fx-background-color: #1976D2; -fx-text-fill: white; -fx-font-weight: bold; -fx-padding: 7 18;");
        submitBtn.setOnAction(e -> onSubmit());

        Button clearBtn = new Button("Clear");
        clearBtn.setStyle("-fx-padding: 7 14;");
        clearBtn.setOnAction(e -> onClear());

        HBox actionRow = new HBox(10, submitBtn, clearBtn);
        actionRow.setAlignment(Pos.CENTER_LEFT);

        VBox builder = new VBox(10,
            srcHeader, srcRow,
            new Separator(),
            elemHeader, addBtns, elementCountLabel, rowsScroll,
            new Separator(),
            actionRow
        );
        builder.setMinWidth(0);
        builder.setPadding(new Insets(12));
        builder.setStyle("-fx-background-color: #fafafa;");
        return builder;
    }

    private void setAcFieldsVisible(boolean visible) {
        freqLabel.setVisible(visible);
        freqLabel.setManaged(visible);
        sourceFreqField.setVisible(visible);
        sourceFreqField.setManaged(visible);
    }

    private void addElementRow(String type, String defaultValue) {
        if (!ctrl.canAddElement()) {
            showAlert(Alert.AlertType.WARNING, "Limit Reached",
                "A maximum of " + CircuitController.MAX_ELEMENTS + " elements can be added.");
            return;
        }
        double val = parseDouble(defaultValue, 100.0);
        Component comp = switch (type) {
            case "Resistor"  -> ctrl.addResistor(val);
            case "Capacitor" -> ctrl.addCapacitor(val);
            case "Inductor"  -> ctrl.addInductor(val);
            default -> throw new IllegalArgumentException("Unknown type: " + type);
        };

        String unit = unitOf(comp);
        Label nameLbl = new Label(comp.getId());
        nameLbl.setPrefWidth(34);
        nameLbl.setFont(Font.font("SansSerif", FontWeight.BOLD, 12));

        Label typeLbl = new Label(type);
        typeLbl.setPrefWidth(72);

        TextField valField = new TextField(defaultValue);
        valField.setPrefWidth(95);

        Label unitLbl = new Label(unit);
        unitLbl.setPrefWidth(22);

        Button delBtn = new Button("✕");
        delBtn.setStyle("-fx-padding: 2 7;");

        HBox rowBox = new HBox(8, nameLbl, typeLbl, valField, unitLbl, delBtn);
        rowBox.setAlignment(Pos.CENTER_LEFT);
        rowBox.setPadding(new Insets(4, 6, 4, 6));
        rowBox.setStyle("-fx-background-color: white; -fx-border-color: #dddddd; -fx-border-radius: 4;");

        InputRow row = new InputRow(comp, valField, rowBox);
        delBtn.setOnAction(e -> {
            ctrl.removeElement(comp);
            inputRows.remove(row);
            elementRowsBox.getChildren().remove(rowBox);
            lastResult = null;
            selectedElementId = null;
            updateAddButtons();
            redrawCanvas();
            setStatus("Removed " + comp.getId());
        });

        inputRows.add(row);
        elementRowsBox.getChildren().add(rowBox);
        updateAddButtons();
        redrawCanvas();
    }

    private void updateAddButtons() {
        boolean canAdd = ctrl.canAddElement();
        btnAddR.setDisable(!canAdd);
        btnAddC.setDisable(!canAdd);
        btnAddL.setDisable(!canAdd);
        elementCountLabel.setText("Elements: " + inputRows.size() + " / " + CircuitController.MAX_ELEMENTS);
    }

    // --------------------------------------------------------- output pane

    private Node buildOutputPane() {
        // Diagram canvas (managed=false prevents Canvas size from feeding back into Pane layout)
        canvas = new Canvas(650, 340);
        canvas.setManaged(false);
        gc = canvas.getGraphicsContext2D();

        Pane canvasHolder = new Pane(canvas);
        canvasHolder.setStyle("-fx-background-color: white; -fx-border-color: #dcdcdc;");
        canvasHolder.setMinSize(0, 160);
        canvas.widthProperty().bind(canvasHolder.widthProperty());
        canvas.heightProperty().bind(canvasHolder.heightProperty());
        canvas.widthProperty().addListener(o -> redrawCanvas());
        canvas.heightProperty().addListener(o -> redrawCanvas());

        canvas.setOnMouseClicked(e -> handleCanvasClick(e.getX(), e.getY()));

        inspectLabel = new Label("Click an element on the diagram after Submit to inspect U and I.");
        inspectLabel.setStyle("-fx-background-color: #eef5ff; -fx-padding: 6 10; -fx-border-color: #c5dcf7; -fx-border-radius: 4;");
        inspectLabel.setMaxWidth(Double.MAX_VALUE);

        // Analysis table (columns = elements, rows = U, I, R)
        Label tableTitle = new Label("Circuit Analysis Table");
        tableTitle.setFont(Font.font("SansSerif", FontWeight.BOLD, 13));

        analysisTable = new TableView<>();
        analysisTable.setPrefHeight(125);
        analysisTable.setMinHeight(105);
        analysisTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        analysisTable.setPlaceholder(new Label("Press Submit to analyze the circuit."));

        reqLabel = new Label("Equivalent Resistance (Req): —");
        reqLabel.setFont(Font.font("SansSerif", FontWeight.BOLD, 13));
        reqLabel.setStyle("-fx-padding: 4 0 0 0;");

        VBox out = new VBox(8,
            new Label("Circuit Diagram"),
            canvasHolder,
            inspectLabel,
            tableTitle,
            analysisTable,
            reqLabel
        );
        out.setPadding(new Insets(12));
        VBox.setVgrow(canvasHolder, Priority.ALWAYS);
        return out;
    }

    private Node buildStatusBar() {
        statusLabel = new Label("Ready.");
        statusLabel.setPadding(new Insets(5, 10, 5, 10));
        HBox bar = new HBox(statusLabel);
        bar.setStyle("-fx-background-color: #f0f0f0; -fx-border-color: #cccccc; -fx-border-width: 1 0 0 0;");
        return bar;
    }

    // --------------------------------------------------------- actions

    private void onSubmit() {
        // 1. Read source values
        double v;
        try {
            v = Double.parseDouble(sourceVoltageField.getText().trim());
        } catch (NumberFormatException ex) {
            showAlert(Alert.AlertType.ERROR, "Invalid Input", "Please enter a valid voltage for the source.");
            return;
        }
        if ("DC".equals(sourceTypeCombo.getValue())) {
            ctrl.setDCSource(v);
        } else {
            double f;
            try {
                f = Double.parseDouble(sourceFreqField.getText().trim());
            } catch (NumberFormatException ex) {
                showAlert(Alert.AlertType.ERROR, "Invalid Input", "Please enter a valid frequency (Hz) for the AC source.");
                return;
            }
            ctrl.setACSource(v, f);
        }

        // 2. Sync element parameter values from text fields
        for (InputRow row : inputRows) {
            double val;
            try {
                val = Double.parseDouble(row.valueField().getText().trim());
            } catch (NumberFormatException ex) {
                showAlert(Alert.AlertType.ERROR, "Invalid Input",
                    "Please enter a valid numeric value for " + row.component().getId() + ".");
                return;
            }
            Component c = row.component();
            if (c instanceof Resistor r) r.setResistance(val);
            else if (c instanceof Capacitor cap) cap.setCapacitance(val);
            else if (c instanceof Inductor ind) ind.setInductance(val);
        }

        // 3. Run analysis
        AnalysisResult res = ctrl.analyze();
        if (!res.isOk()) {
            lastResult = null;
            analysisTable.getColumns().clear();
            analysisTable.getItems().clear();
            reqLabel.setText("Equivalent Resistance (Req): —");
            redrawCanvas();

            if (res.isShortCircuit()) {
                setStatus("❌ Short circuit on " + res.getFaultyElement());
                showAlert(Alert.AlertType.ERROR, "Short Circuit Detected", res.getError());
            } else {
                setStatus("❌ " + res.getError());
                showAlert(Alert.AlertType.WARNING, "Cannot Analyze", res.getError());
            }
            return;
        }

        lastResult = res;
        selectedElementId = null;
        populateAnalysisTable(res);
        updateReqLabel(res);
        redrawCanvas();
        inspectLabel.setText("Click any element on the diagram to inspect its Voltage (U) and Current (I).");
        setStatus("✅ Analysis complete (" + ctrl.getCircuitType() + ", "
            + (ctrl.getSource().isDC() ? "DC" : "AC " + ctrl.getSource().getFrequency() + " Hz") + ").");
    }

    private void onClear() {
        ctrl.clearElements();
        inputRows.clear();
        elementRowsBox.getChildren().clear();
        lastResult = null;
        selectedElementId = null;
        analysisTable.getColumns().clear();
        analysisTable.getItems().clear();
        reqLabel.setText("Equivalent Resistance (Req): —");
        inspectLabel.setText("Click an element on the diagram after Submit to inspect U and I.");
        updateAddButtons();
        redrawCanvas();
        setStatus("Cleared all elements.");
    }

    // --------------------------------------------------------- table population

    private void populateAnalysisTable(AnalysisResult res) {
        analysisTable.getColumns().clear();
        analysisTable.getItems().clear();

        List<ElementResult> list = res.getElementResults();
        int cols = list.size() + 2; // Quantity + elements + Unit

        TableColumn<String[], String> qtyCol = new TableColumn<>("");
        qtyCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue()[0]));
        qtyCol.setStyle("-fx-font-weight: bold;");
        analysisTable.getColumns().add(qtyCol);

        for (int i = 0; i < list.size(); i++) {
            final int colIdx = i + 1;
            TableColumn<String[], String> elCol = new TableColumn<>(list.get(i).element().getId());
            elCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue()[colIdx]));
            analysisTable.getColumns().add(elCol);
        }

        TableColumn<String[], String> unitCol = new TableColumn<>("Unit");
        unitCol.setCellValueFactory(data -> new SimpleStringProperty(data.getValue()[cols - 1]));
        analysisTable.getColumns().add(unitCol);

        String[] rowU = new String[cols];
        String[] rowI = new String[cols];
        String[] rowR = new String[cols];

        rowU[0] = "U (Voltage)";
        rowI[0] = "I (Current intensity)";
        rowR[0] = "R (Resistance)";

        rowU[cols - 1] = "V";
        rowI[cols - 1] = "A";
        rowR[cols - 1] = "Ω";

        for (int i = 0; i < list.size(); i++) {
            ElementResult er = list.get(i);
            rowU[i + 1] = formatComplex(er.voltage());
            rowI[i + 1] = formatComplex(er.current());
            rowR[i + 1] = er.openCircuit() ? "∞" : formatComplex(er.impedance());
        }

        analysisTable.setItems(FXCollections.observableArrayList(rowU, rowI, rowR));
    }

    private void updateReqLabel(AnalysisResult res) {
        if (res.isOpenEquivalent()) {
            reqLabel.setText("Equivalent Resistance (Req): ∞ Ω (Open circuit)");
        } else {
            reqLabel.setText("Equivalent Resistance (Req): " + formatComplex(res.getEquivalentResistance()) + " Ω");
        }
    }

    // --------------------------------------------------------- diagram drawing

    private void redrawCanvas() {
        hitBoxes.clear();
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) return;

        gc.setFill(Color.WHITE);
        gc.fillRect(0, 0, w, h);

        List<Component> elems = ctrl.getElements();
        if (ctrl.getCircuitType() == CircuitType.SERIAL) {
            drawSerialDiagram(w, h, elems);
        } else {
            drawParallelDiagram(w, h, elems);
        }
    }

    private void drawSerialDiagram(double w, double h, List<Component> elems) {
        double left = 70, right = w - 70;
        double topY = h * 0.30;
        double botY = h * 0.72;

        // Outer loop wires
        gc.setStroke(Color.DIMGRAY);
        gc.setLineWidth(2);
        gc.strokeLine(left, topY, left, botY);
        gc.strokeLine(right, topY, right, botY);
        gc.strokeLine(left, botY, right, botY);

        // Source in the lower branch
        drawSourceSymbol(w / 2, botY, false);

        // Upper branch with N elements in series
        if (elems.isEmpty()) {
            gc.strokeLine(left, topY, right, topY);
            gc.setFill(Color.GRAY);
            gc.setFont(Font.font("SansSerif", 12));
            gc.fillText("Add elements on the left", w / 2 - 70, topY - 15);
            return;
        }

        int n = elems.size();
        double span = right - left;
        double step = span / n;

        for (int i = 0; i < n; i++) {
            double segStart = left + i * step;
            double segEnd = segStart + step;
            double cx = (segStart + segEnd) / 2;
            double halfElem = 24;

            gc.setStroke(Color.DIMGRAY);
            gc.setLineWidth(2);
            gc.strokeLine(segStart, topY, cx - halfElem, topY);
            gc.strokeLine(cx + halfElem, topY, segEnd, topY);

            drawElementSymbol(elems.get(i), cx, topY, true);
        }
    }

    private void drawParallelDiagram(double w, double h, List<Component> elems) {
        double topY = 55, botY = h - 55;
        double srcX = 85;
        int n = elems.size();
        double rightMost = n == 0 ? w - 85 : Math.max(srcX + 120, w - 70);

        // Top and bottom rails
        gc.setStroke(Color.DIMGRAY);
        gc.setLineWidth(2);
        gc.strokeLine(srcX, topY, rightMost, topY);
        gc.strokeLine(srcX, botY, rightMost, botY);

        // Left-most vertical branch: voltage source
        gc.strokeLine(srcX, topY, srcX, (topY + botY) / 2 - 22);
        gc.strokeLine(srcX, (topY + botY) / 2 + 22, srcX, botY);
        drawSourceSymbol(srcX, (topY + botY) / 2, true);

        if (n == 0) {
            gc.setFill(Color.GRAY);
            gc.setFont(Font.font("SansSerif", 12));
            gc.fillText("Add elements on the left", (srcX + rightMost) / 2 - 70, (topY + botY) / 2);
            return;
        }

        double available = rightMost - srcX;
        double step = available / n;
        double cy = (topY + botY) / 2;

        for (int i = 0; i < n; i++) {
            double bx = srcX + (i + 0.7) * step;
            if (bx > rightMost) bx = rightMost;
            double halfElem = 24;

            gc.setStroke(Color.DIMGRAY);
            gc.setLineWidth(2);
            gc.strokeLine(bx, topY, bx, cy - halfElem);
            gc.strokeLine(bx, cy + halfElem, bx, botY);

            drawElementSymbol(elems.get(i), bx, cy, false);
        }
    }

    private void drawSourceSymbol(double cx, double cy, boolean vertical) {
        double r = 20;
        gc.setFill(Color.WHITE);
        gc.fillOval(cx - r, cy - r, 2 * r, 2 * r);
        gc.setStroke(Color.CRIMSON);
        gc.setLineWidth(2.2);
        gc.strokeOval(cx - r, cy - r, 2 * r, 2 * r);

        VoltageSource vs = ctrl.getSource();
        gc.setFill(Color.CRIMSON);
        gc.setFont(Font.font("SansSerif", FontWeight.BOLD, 13));
        if (vs.isDC()) {
            gc.fillText("+  −", cx - 12, cy + 5);
        } else {
            gc.fillText("~", cx - 4, cy + 5);
        }

        String label = vs.isDC()
            ? String.format("DC %.4g V", vs.getVoltage())
            : String.format("AC %.4g V, %.4g Hz", vs.getVoltage(), vs.getFrequency());
        gc.setFill(Color.DARKRED);
        gc.setFont(Font.font("SansSerif", FontWeight.BOLD, 11));
        if (vertical) {
            gc.fillText(label, cx - 35, cy + r + 15);
        } else {
            gc.fillText(label, cx - 35, cy + r + 16);
        }
    }

    private void drawElementSymbol(Component c, double cx, double cy, boolean horizontal) {
        boolean selected = c.getId().equals(selectedElementId);
        Color stroke = selected ? Color.DARKORANGE : elementColor(c);

        // Hit box for click-to-inspect
        hitBoxes.add(new HitBox(c.getId(), cx - 30, cy - 30, 60, 60));

        if (selected) {
            gc.setFill(Color.rgb(255, 235, 190, 0.7));
            gc.fillRoundRect(cx - 28, cy - 28, 56, 56, 8, 8);
            gc.setStroke(Color.DARKORANGE);
            gc.setLineWidth(1.5);
            gc.strokeRoundRect(cx - 28, cy - 28, 56, 56, 8, 8);
        }

        gc.setStroke(stroke);
        gc.setLineWidth(2.4);

        if (c instanceof Resistor) {
            if (horizontal) {
                gc.setFill(Color.WHITE);
                gc.fillRect(cx - 24, cy - 10, 48, 20);
                gc.strokeRect(cx - 24, cy - 10, 48, 20);
            } else {
                gc.setFill(Color.WHITE);
                gc.fillRect(cx - 10, cy - 24, 20, 48);
                gc.strokeRect(cx - 10, cy - 24, 20, 48);
            }
        } else if (c instanceof Capacitor) {
            if (horizontal) {
                gc.strokeLine(cx - 24, cy, cx - 5, cy);
                gc.strokeLine(cx + 5, cy, cx + 24, cy);
                gc.strokeLine(cx - 5, cy - 14, cx - 5, cy + 14);
                gc.strokeLine(cx + 5, cy - 14, cx + 5, cy + 14);
            } else {
                gc.strokeLine(cx, cy - 24, cx, cy - 5);
                gc.strokeLine(cx, cy + 5, cx, cy + 24);
                gc.strokeLine(cx - 14, cy - 5, cx + 14, cy - 5);
                gc.strokeLine(cx - 14, cy + 5, cx + 14, cy + 5);
            }
        } else if (c instanceof Inductor) {
            if (horizontal) {
                for (int k = 0; k < 4; k++) {
                    double x0 = cx - 24 + k * 12;
                    gc.strokeArc(x0, cy - 7, 12, 14, 0, 180, javafx.scene.shape.ArcType.OPEN);
                }
            } else {
                for (int k = 0; k < 4; k++) {
                    double y0 = cy - 24 + k * 12;
                    gc.strokeArc(cx - 7, y0, 14, 12, 270, 180, javafx.scene.shape.ArcType.OPEN);
                }
            }
        }

        // Name + parameter value label
        String text = c.getId() + " (" + valueText(c) + ")";
        gc.setFill(Color.BLACK);
        gc.setFont(Font.font("SansSerif", FontWeight.BOLD, 11));
        if (horizontal) {
            gc.fillText(text, cx - 32, cy - 18);
        } else {
            gc.fillText(text, cx + 15, cy + 4);
        }
    }

    private void handleCanvasClick(double x, double y) {
        for (HitBox hb : hitBoxes) {
            if (hb.contains(x, y)) {
                selectedElementId = hb.elementId();
                redrawCanvas();
                if (lastResult != null && lastResult.isOk()) {
                    lastResult.getElementResults().stream()
                        .filter(er -> er.element().getId().equals(selectedElementId))
                        .findFirst()
                        .ifPresent(er -> inspectLabel.setText(String.format(
                            "Selected %s (%s):   U = %s V   |   I = %s A   |   R = %s Ω",
                            er.element().getId(),
                            valueText(er.element()),
                            formatComplex(er.voltage()),
                            formatComplex(er.current()),
                            er.openCircuit() ? "∞" : formatComplex(er.impedance())
                        )));
                } else {
                    inspectLabel.setText("Selected " + selectedElementId + ". Press Submit to view U and I.");
                }
                return;
            }
        }
    }

    // --------------------------------------------------------- formatting & helpers

    private static Color elementColor(Component c) {
        if (c instanceof Resistor)  return Color.STEELBLUE;
        if (c instanceof Capacitor) return Color.SEAGREEN;
        if (c instanceof Inductor)  return Color.DARKORCHID;
        return Color.GRAY;
    }

    private static String unitOf(Component c) {
        if (c instanceof Resistor)  return "Ω";
        if (c instanceof Capacitor) return "F";
        if (c instanceof Inductor)  return "H";
        return "";
    }

    private static String valueText(Component c) {
        if (c instanceof Resistor r)     return String.format("%.4g Ω", r.getResistance());
        if (c instanceof Capacitor cap)  return String.format("%.4g F", cap.getCapacitance());
        if (c instanceof Inductor ind)   return String.format("%.4g H", ind.getInductance());
        return "";
    }

    private static String formatComplex(Complex c) {
        if (c == null) return "—";
        double re = Math.abs(c.real()) < 1e-12 ? 0.0 : c.real();
        double im = Math.abs(c.imag()) < 1e-12 ? 0.0 : c.imag();
        if (im == 0.0) {
            return String.format("%.4g", re);
        }
        if (re == 0.0) {
            return String.format("%.4gi", im);
        }
        String sign = im < 0 ? " - " : " + ";
        return String.format("%.4g%s%.4gi", re, sign, Math.abs(im));
    }

    private static double parseDouble(String s, double def) {
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return def; }
    }

    private void showAlert(Alert.AlertType type, String title, String msg) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.showAndWait();
    }

    private void setStatus(String msg) {
        if (statusLabel != null) statusLabel.setText(msg);
    }

    private record InputRow(Component component, TextField valueField, HBox box) {}

    private record HitBox(String elementId, double x, double y, double w, double h) {
        boolean contains(double px, double py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }
}
