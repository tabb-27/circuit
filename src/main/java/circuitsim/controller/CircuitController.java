package circuitsim.controller;

import circuitsim.logic.CircuitAnalyzer;
import circuitsim.logic.CircuitAnalyzer.AnalysisResult;
import circuitsim.model.*;

import java.util.*;

/**
 * Coordinates between the UI (CircuitView), model (Component/VoltageSource),
 * and analysis backend (CircuitAnalyzer).
 */
public class CircuitController {

    public static final int MAX_ELEMENTS = 5;

    public enum CircuitType {
        SERIAL, PARALLEL
    }

    private CircuitType circuitType = CircuitType.SERIAL;
    private VoltageSource source = new VoltageSource("VS", 12.0, 0.0, 0.0);
    private final List<Component> elements = new ArrayList<>();
    private int elementCounter = 0;

    // --------------------------------------------------------- configuration

    public CircuitType getCircuitType() {
        return circuitType;
    }

    public void setCircuitType(CircuitType circuitType) {
        this.circuitType = Objects.requireNonNull(circuitType);
    }

    public VoltageSource getSource() {
        return source;
    }

    public void setDCSource(double voltage) {
        this.source = new VoltageSource("VS", voltage, 0.0, 0.0);
    }

    public void setACSource(double voltage, double frequencyHz) {
        this.source = new VoltageSource("VS", voltage, frequencyHz, 0.0);
    }

    public List<Component> getElements() {
        return Collections.unmodifiableList(elements);
    }

    public boolean canAddElement() {
        return elements.size() < MAX_ELEMENTS;
    }

    // --------------------------------------------------------- element CRUD

    public Resistor addResistor(double resistance) {
        ensureCapacity();
        String id = "R" + (++elementCounter);
        Resistor r = new Resistor(id, resistance);
        elements.add(r);
        return r;
    }

    public Capacitor addCapacitor(double capacitance) {
        ensureCapacity();
        String id = "C" + (++elementCounter);
        Capacitor c = new Capacitor(id, capacitance);
        elements.add(c);
        return c;
    }

    public Inductor addInductor(double inductance) {
        ensureCapacity();
        String id = "L" + (++elementCounter);
        Inductor l = new Inductor(id, inductance);
        elements.add(l);
        return l;
    }

    public void removeElement(Component element) {
        elements.remove(element);
    }

    public void clearElements() {
        elements.clear();
        elementCounter = 0;
    }

    private void ensureCapacity() {
        if (!canAddElement()) {
            throw new IllegalStateException("Maximum of " + MAX_ELEMENTS + " elements reached.");
        }
    }

    // --------------------------------------------------------- delegation to logic

    public AnalysisResult analyze() {
        return CircuitAnalyzer.analyze(circuitType == CircuitType.SERIAL, source, elements);
    }
}
