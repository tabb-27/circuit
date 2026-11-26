package circuitsim.controller;

import circuitsim.model.*;

import java.util.*;

/**
 * Coordinates the Series/Parallel circuit construction, validation,
 * short-circuit detection, and electrical analysis using Complex arithmetic.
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

    // --------------------------------------------------------- analysis

    public AnalysisResult analyze() {
        if (elements.isEmpty()) {
            return AnalysisResult.error("Please add at least 1 circuit element.");
        }

        double freq = source.getFrequency();
        boolean isDC = source.isDC();
        if (!isDC && freq <= 0) {
            return AnalysisResult.error("AC frequency must be greater than 0 Hz.");
        }

        for (Component c : elements) {
            if (c instanceof Resistor r && r.getResistance() < 0) {
                return AnalysisResult.error("Resistance of " + r.getId() + " cannot be negative.");
            }
            if (c instanceof Capacitor cap && cap.getCapacitance() <= 0) {
                return AnalysisResult.error("Capacitance of " + cap.getId() + " must be greater than 0.");
            }
            if (c instanceof Inductor ind && ind.getInductance() <= 0) {
                return AnalysisResult.error("Inductance of " + ind.getId() + " must be greater than 0.");
            }
        }

        return circuitType == CircuitType.SERIAL
            ? analyzeSerial(isDC, freq)
            : analyzeParallel(isDC, freq);
    }

    private AnalysisResult analyzeSerial(boolean isDC, double freq) {
        Complex vSource = new Complex(source.getVoltage(), 0.0);
        boolean hasOpenCapacitor = false;
        int capacitorCount = 0;

        Complex rEq = Complex.ZERO;
        List<Complex> impedances = new ArrayList<>();
        List<Boolean> isOpen = new ArrayList<>();

        for (Component c : elements) {
            if (isDC && c instanceof Capacitor) {
                hasOpenCapacitor = true;
                capacitorCount++;
                impedances.add(null);
                isOpen.add(true);
            } else {
                Complex z = impedanceOf(c, isDC, freq);
                impedances.add(z);
                isOpen.add(false);
                rEq = rEq.add(z);
            }
        }

        if (!hasOpenCapacitor && rEq.magnitude() < 1e-12) {
            List<String> zeroIds = new ArrayList<>();
            for (int i = 0; i < elements.size(); i++) {
                if (impedances.get(i).magnitude() < 1e-12) {
                    zeroIds.add(elements.get(i).getId());
                }
            }
            String culprit = zeroIds.isEmpty() ? elements.get(0).getId() : String.join(", ", zeroIds);
            return AnalysisResult.shortCircuit(
                culprit,
                "Short circuit detected in serial circuit (total impedance is 0 Ω). "
                + "Please change element(s): " + culprit + "."
            );
        }

        List<ElementResult> results = new ArrayList<>();
        if (hasOpenCapacitor) {
            for (int i = 0; i < elements.size(); i++) {
                Component c = elements.get(i);
                Complex u = isOpen.get(i) ? vSource.divide(capacitorCount) : Complex.ZERO;
                results.add(new ElementResult(c, u, Complex.ZERO, impedances.get(i), isOpen.get(i)));
            }
            return AnalysisResult.ok(results, null, true);
        }

        Complex current = vSource.divide(rEq);
        for (int i = 0; i < elements.size(); i++) {
            Component c = elements.get(i);
            Complex z = impedances.get(i);
            Complex u = current.multiply(z);
            results.add(new ElementResult(c, u, current, z, false));
        }
        return AnalysisResult.ok(results, rEq, false);
    }

    private AnalysisResult analyzeParallel(boolean isDC, double freq) {
        Complex vSource = new Complex(source.getVoltage(), 0.0);

        for (Component c : elements) {
            if (isDC && c instanceof Inductor) {
                return AnalysisResult.shortCircuit(
                    c.getId(),
                    "Short circuit detected! Inductor " + c.getId()
                    + " acts as a 0 Ω short circuit in a parallel DC circuit. Please change or remove " + c.getId() + "."
                );
            }
            if (c instanceof Resistor r && r.getResistance() == 0.0) {
                return AnalysisResult.shortCircuit(
                    c.getId(),
                    "Short circuit detected! Resistor " + c.getId()
                    + " has 0 Ω resistance. Please change or remove " + c.getId() + "."
                );
            }
        }

        List<ElementResult> results = new ArrayList<>();
        Complex yEq = Complex.ZERO;

        for (Component c : elements) {
            if (isDC && c instanceof Capacitor) {
                results.add(new ElementResult(c, vSource, Complex.ZERO, null, true));
            } else {
                Complex z = impedanceOf(c, isDC, freq);
                Complex iBranch = vSource.divide(z);
                yEq = yEq.add(Complex.ONE.divide(z));
                results.add(new ElementResult(c, vSource, iBranch, z, false));
            }
        }

        if (yEq.magnitude() < 1e-12) {
            return AnalysisResult.ok(results, null, true);
        }

        Complex rEq = Complex.ONE.divide(yEq);
        return AnalysisResult.ok(results, rEq, false);
    }

    private static Complex impedanceOf(Component c, boolean isDC, double freq) {
        if (c instanceof Resistor r) {
            return new Complex(r.getResistance(), 0.0);
        }
        double omega = 2.0 * Math.PI * freq;
        if (c instanceof Capacitor cap) {
            return new Complex(0.0, -1.0 / (omega * cap.getCapacitance()));
        }
        if (c instanceof Inductor ind) {
            if (isDC) {
                return Complex.ZERO;
            }
            return new Complex(0.0, omega * ind.getInductance());
        }
        throw new IllegalArgumentException("Unsupported component: " + c.getClass().getName());
    }

    // --------------------------------------------------------- DTOs

    public record ElementResult(
        Component element,
        Complex voltage,
        Complex current,
        Complex impedance,
        boolean openCircuit
    ) {}

    public static final class AnalysisResult {
        private final boolean ok;
        private final boolean shortCircuit;
        private final String faultyElement;
        private final String error;
        private final List<ElementResult> elementResults;
        private final Complex equivalentResistance;
        private final boolean openEquivalent;

        private AnalysisResult(boolean ok, boolean shortCircuit, String faultyElement, String error,
                               List<ElementResult> elementResults, Complex equivalentResistance,
                               boolean openEquivalent) {
            this.ok = ok;
            this.shortCircuit = shortCircuit;
            this.faultyElement = faultyElement;
            this.error = error;
            this.elementResults = elementResults;
            this.equivalentResistance = equivalentResistance;
            this.openEquivalent = openEquivalent;
        }

        public static AnalysisResult ok(List<ElementResult> results, Complex rEq, boolean openEq) {
            return new AnalysisResult(true, false, null, null, List.copyOf(results), rEq, openEq);
        }

        public static AnalysisResult shortCircuit(String elementId, String msg) {
            return new AnalysisResult(false, true, elementId, msg, List.of(), null, false);
        }

        public static AnalysisResult error(String msg) {
            return new AnalysisResult(false, false, null, msg, List.of(), null, false);
        }

        public boolean isOk()                        { return ok; }
        public boolean isShortCircuit()              { return shortCircuit; }
        public String getFaultyElement()             { return faultyElement; }
        public String getError()                     { return error; }
        public List<ElementResult> getElementResults() { return elementResults; }
        public Complex getEquivalentResistance()     { return equivalentResistance; }
        public boolean isOpenEquivalent()            { return openEquivalent; }
    }
}
