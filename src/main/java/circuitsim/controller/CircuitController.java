package circuitsim.controller;

import circuitsim.logic.CircuitAnalyzer;
import circuitsim.logic.CircuitAnalyzer.AnalysisResult;
import circuitsim.logic.CircuitAnalyzer.ElementResult;
import circuitsim.model.*;

import java.util.*;

/**
 * Coordinates between the UI (CircuitView), model (Component/VoltageSource),
 * and analysis backend (CircuitAnalyzer).
 * CircuitView interacts exclusively with this controller using plain IDs and DTOs.
 */
public class CircuitController {

    public static final int MAX_ELEMENTS = 5;

    public enum CircuitType {
        SERIAL, PARALLEL
    }

    public record ElementInfo(String id, String type, String unit, String valueText) {}

    public record ElementResultInfo(String id, String voltage, String current, String resistance) {}

    public record AnalysisSummary(
        boolean ok,
        boolean shortCircuit,
        String error,
        String reqText,
        List<ElementResultInfo> results
    ) {}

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

    public void setDCSource(double voltage) {
        this.source = new VoltageSource("VS", voltage, 0.0, 0.0);
    }

    public void setACSource(double voltage, double frequencyHz) {
        this.source = new VoltageSource("VS", voltage, frequencyHz, 0.0);
    }

    public String getSourceLabel() {
        return source.isDC()
            ? String.format("DC %.4g V", source.getVoltage())
            : String.format("AC %.4g V, %.4g Hz", source.getVoltage(), source.getFrequency());
    }

    public boolean canAddElement() {
        return elements.size() < MAX_ELEMENTS;
    }

    // --------------------------------------------------------- element CRUD

    public ElementInfo addElement(String type, double value) {
        ensureCapacity();
        Component c = switch (type) {
            case "Resistor"  -> new Resistor("R" + (++elementCounter), value);
            case "Capacitor" -> new Capacitor("C" + (++elementCounter), value);
            case "Inductor"  -> new Inductor("L" + (++elementCounter), value);
            default -> throw new IllegalArgumentException("Unknown element type: " + type);
        };
        elements.add(c);
        return toInfo(c);
    }

    public void updateElementValue(String id, double value) {
        for (Component c : elements) {
            if (c.getId().equals(id)) {
                if (c instanceof Resistor r) r.setResistance(value);
                else if (c instanceof Capacitor cap) cap.setCapacitance(value);
                else if (c instanceof Inductor ind) ind.setInductance(value);
                return;
            }
        }
        throw new NoSuchElementException("Unknown element: " + id);
    }

    public void removeElement(String id) {
        elements.removeIf(c -> c.getId().equals(id));
    }

    public void clearElements() {
        elements.clear();
        elementCounter = 0;
    }

    public List<ElementInfo> getElementInfos() {
        List<ElementInfo> list = new ArrayList<>(elements.size());
        for (Component c : elements) {
            list.add(toInfo(c));
        }
        return Collections.unmodifiableList(list);
    }

    private void ensureCapacity() {
        if (!canAddElement()) {
            throw new IllegalStateException("Maximum of " + MAX_ELEMENTS + " elements reached.");
        }
    }

    // --------------------------------------------------------- delegation to logic

    public AnalysisSummary analyze() {
        AnalysisResult res = CircuitAnalyzer.analyze(circuitType == CircuitType.SERIAL, source, elements);
        if (!res.isOk()) {
            return new AnalysisSummary(false, res.isShortCircuit(), res.getError(), "—", List.of());
        }
        List<ElementResultInfo> rows = new ArrayList<>();
        for (ElementResult er : res.getElementResults()) {
            rows.add(new ElementResultInfo(
                er.element().getId(),
                fmt(er.voltage()),
                fmt(er.current()),
                er.openCircuit() ? "∞" : fmt(er.impedance())
            ));
        }
        String reqText = res.isOpenEquivalent()
            ? "∞ Ω (Open circuit)"
            : fmt(res.getEquivalentResistance()) + " Ω";
        return new AnalysisSummary(true, false, null, reqText, Collections.unmodifiableList(rows));
    }

    // --------------------------------------------------------- formatting helpers

    private static ElementInfo toInfo(Component c) {
        if (c instanceof Resistor r) {
            return new ElementInfo(c.getId(), "Resistor", "Ω", String.format("%.4g Ω", r.getResistance()));
        }
        if (c instanceof Capacitor cap) {
            return new ElementInfo(c.getId(), "Capacitor", "F", String.format("%.4g F", cap.getCapacitance()));
        }
        if (c instanceof Inductor ind) {
            return new ElementInfo(c.getId(), "Inductor", "H", String.format("%.4g H", ind.getInductance()));
        }
        return new ElementInfo(c.getId(), c.getClass().getSimpleName(), "", "");
    }

    private static String fmt(Complex c) {
        if (c == null) return "—";
        double re = Math.abs(c.real()) < 1e-12 ? 0.0 : c.real();
        double im = Math.abs(c.imag()) < 1e-12 ? 0.0 : c.imag();
        if (im == 0.0) return String.format("%.4g", re);
        if (re == 0.0) return String.format("%.4gi", im);
        return String.format("%.4g %s %.4gi", re, im < 0 ? "-" : "+", Math.abs(im));
    }
}
