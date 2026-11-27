package circuitsim.logic;
import circuitsim.model.*;
import java.util.*;
public class CircuitAnalyzer {
    private final CircuitSolution solution;
    public CircuitAnalyzer(CircuitSolution solution) {
        this.solution = solution;
    }
    public Complex getNodeVoltage(int node, double freq) {
        CircuitSolution.MnaResult result = getResult(freq);

        if (node == solution.getGround()) {
            return new Complex(0);
        }

        Integer index = solution.getNodeIndex().get(node);

        if (index == null) {
            throw new IllegalArgumentException("Unknown node: " + node);
        }

        return result.getSolution()[index];
    }

    public Complex getVoltage(Edge edge, double freq) {
        Complex va = getNodeVoltage(edge.getFrom(), freq);
        Complex vb = getNodeVoltage(edge.getTo(), freq);

        return Complex.subtract(va, vb);
    }
    public Complex getCurrent(Edge edge, double freq) {
        Component component = edge.getComponent();
        if (component instanceof VoltageSource || (freq == 0.0 && component instanceof Inductor)) {
            CircuitSolution.MnaResult result = getResult(freq);
            Integer index = result.getSourceIndex().get(edge);
            if (index == null) {throw new IllegalArgumentException("Missing MNA current for edge");
            }
            return result.getSolution()[index];
        }
        Complex voltage = getVoltage(edge, freq);
        double omega = 2.0 * Math.PI * freq;

        if (component instanceof Resistor resistor) {
            return voltage.divide(resistor.getResistance());
        }

        if (component instanceof Capacitor capacitor) {
            return voltage.multiply(Complex.I.multiply(omega * capacitor.getCapacitance()));
        }
        if (component instanceof Inductor inductor) {
            return voltage.divide(Complex.I.multiply(omega * inductor.getInductance()));
        }
        throw new IllegalArgumentException(
            "Unsupported component: " + component.getClass().getName()
        );
    }


    public Set<Double> getFrequencies() {
        return solution.getResults().keySet();
    }

    private CircuitSolution.MnaResult getResult(double freq) {
        CircuitSolution.MnaResult result = solution.getResults().get(freq);

        if (result == null) {
            throw new IllegalArgumentException("Frequency not solved: " + freq);
        }

        return result;
    }
    
    public double getVoltageRMS(Edge edge) {
        double sum = 0.0;
        for (double freq : getFrequencies()) {
            Complex voltage = getVoltage(edge, freq);

            if (freq == 0.0) {
                sum += voltage.magnitudeSquared();
            } 
            else {
                sum += voltage.magnitudeSquared() / 2.0;
            }
        }

        return Math.sqrt(sum);
    }

    public double getCurrentRMS(Edge edge) {
        double sum = 0.0;

        for (double freq : getFrequencies()) {
            Complex current = getCurrent(edge, freq);

            if (freq == 0.0) {
                sum += current.magnitudeSquared();
            } 
            else {
                sum += current.magnitudeSquared() / 2.0;
            }
        }

        return Math.sqrt(sum);
    }

    public double getAveragePower(Edge edge) {
        double power = 0.0;

        for (double freq : getFrequencies()) {
            Complex voltage = getVoltage(edge, freq);
            Complex current = getCurrent(edge, freq);

            Complex complexPower =
                voltage.multiply(current.conjugate());

            if (freq == 0.0) {
                power += complexPower.real();
            } 
            else {
                power += complexPower.real() / 2.0;
            }
        }

        return power;
    }

    // --------------------------------------------------------- Series / Parallel Direct Analysis

    public static AnalysisResult analyze(boolean isSerial, VoltageSource source, List<Component> elements) {
        if (elements == null || elements.isEmpty()) {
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

        return isSerial
            ? analyzeSerial(source, elements, isDC, freq)
            : analyzeParallel(source, elements, isDC, freq);
    }

    private static AnalysisResult analyzeSerial(VoltageSource source, List<Component> elements,
                                                boolean isDC, double freq) {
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

    private static AnalysisResult analyzeParallel(VoltageSource source, List<Component> elements,
                                                  boolean isDC, double freq) {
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
