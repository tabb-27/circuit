package circuitsim.model;

public class VoltageSource extends Component {
    private double frequency;
    private double voltage;
    private double phase;

    /** No-arg id-only constructor for subclassing in tests (fields remain 0 / overrideable). */
    public VoltageSource(String id) {
        this(id, 0.0, 0.0, 0.0);
    }

    /** DC source: frequency = 0 */
    public VoltageSource(String id, double voltage) {
        this(id, voltage, 0.0, 0.0);
    }

    /** AC source */
    public VoltageSource(String id, double voltage, double frequency, double phase) {
        super(id);
        this.voltage = voltage;
        this.frequency = frequency;
        this.phase = phase;
    }

    public double getFrequency() { return frequency; }
    public double getVoltage()   { return voltage; }
    public double getPhase()     { return phase; }

    public void setVoltage(double voltage)     { this.voltage = voltage; }
    public void setFrequency(double frequency) { this.frequency = frequency; }
    public void setPhase(double phase)         { this.phase = phase; }

    public boolean isDC() { return frequency == 0.0; }
}
