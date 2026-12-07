package com.networkthreatanalyzer.ui;

import com.networkthreatanalyzer.detection.PacketCodec;
import com.networkthreatanalyzer.model.PacketRecord;
import com.networkthreatanalyzer.reporting.ResultAggregator.AggregatedResult;
import java.awt.*;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.table.TableCellRenderer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;

public final class Dashboard extends JFrame {
    private static final Color BASE = new Color(0x101820);
    private static final Color PANEL = new Color(0x192630);
    private static final Color STRIPE = new Color(0x1D2C37);
    private static final Color LINE = new Color(0x354955);
    private static final Color TEXT = new Color(0xECF3F5);
    private static final Color MUTED = new Color(0xB1C4CF);
    private static final Color CYAN = new Color(0x67DBE8);
    private static final Color GREEN = new Color(0x75DDB0);
    private static final Color AMBER = new Color(0xFFBE74);
    private final JLabel total = new JLabel("—");
    private final JLabel normal = new JLabel("—");
    private final JLabel suspicious = new JLabel("—");

    private static JPanel metric(String label, JLabel value, Color accent) {
        JPanel card = new JPanel(new BorderLayout(0, 3));
        card.setBackground(PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
                BorderFactory.createEmptyBorder(10, 14, 10, 12)));
        JLabel caption = new JLabel(label);
        caption.setForeground(MUTED);
        card.add(caption, BorderLayout.NORTH);
        value.setFont(value.getFont().deriveFont(Font.BOLD, 26f));
        value.setForeground(accent);
        card.add(value);
        return card;
    }

    private static void styleButton(JButton button, boolean primary) {
        button.setBackground(primary ? CYAN : STRIPE);
        button.setForeground(primary ? BASE : TEXT);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(primary ? CYAN : LINE),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private static final class SignalIcon implements Icon {
        @Override public int getIconWidth() { return 42; }
        @Override public int getIconHeight() { return 42; }
        @Override public void paintIcon(Component owner, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.translate(x, y);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0x163841));
                g.fillRoundRect(0, 0, 42, 42, 12, 12);
                g.setColor(CYAN);
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawPolyline(new int[]{6, 13, 18, 23, 28, 35},
                        new int[]{23, 23, 12, 30, 20, 20}, 6);
            } finally {
                g.dispose();
            }
        }
    }

    private static void applyTheme() {
        MetalLookAndFeel.setCurrentTheme(new DefaultMetalTheme() {
            private final ColorUIResource base = new ColorUIResource(BASE);
            private final ColorUIResource panel = new ColorUIResource(PANEL);
            private final ColorUIResource stripe = new ColorUIResource(STRIPE);
            private final ColorUIResource line = new ColorUIResource(LINE);
            private final ColorUIResource text = new ColorUIResource(TEXT);
            private final ColorUIResource muted = new ColorUIResource(MUTED);
            private final ColorUIResource accent = new ColorUIResource(CYAN);
            @Override protected ColorUIResource getWhite() { return panel; }
            @Override protected ColorUIResource getBlack() { return text; }
            @Override protected ColorUIResource getPrimary1() { return line; }
            @Override protected ColorUIResource getPrimary2() { return new ColorUIResource(0x315461); }
            @Override protected ColorUIResource getPrimary3() { return stripe; }
            @Override protected ColorUIResource getSecondary1() { return line; }
            @Override protected ColorUIResource getSecondary2() { return line; }
            @Override protected ColorUIResource getSecondary3() { return panel; }
            @Override public ColorUIResource getFocusColor() { return accent; }
            @Override public ColorUIResource getInactiveControlTextColor() { return muted; }
            @Override public ColorUIResource getDesktopColor() { return base; }
        });
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException e) {
            throw new IllegalStateException("Swing theme unavailable", e);
        }
        FontUIResource font = new FontUIResource("Segoe UI", Font.PLAIN, 14);
        for (Object key : UIManager.getLookAndFeelDefaults().keySet().toArray()) {
            if (UIManager.get(key) instanceof FontUIResource) UIManager.put(key, font);
        }
        UIManager.put("TabbedPane.selected", STRIPE);
        UIManager.put("TabbedPane.contentBorderInsets", new Insets(1, 0, 0, 0));
        UIManager.put("Table.selectionBackground", new Color(0x345565));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("ToolTip.background", STRIPE);
    }

    private final JComboBox<Analysis.Mode> mode = new JComboBox<>(Analysis.Mode.values());
    private final JButton demo = new JButton("Run demo");
    private final JButton open = new JButton("Open PCAP...");
    private final JButton export = new JButton("Export CSV...");
    private final JCheckBox onlyAlerts = new JCheckBox("Suspicious only");
    private final JLabel summary = new JLabel("Open a capture or run the built-in demo.");
    private final JLabel status = new JLabel("Ready");
    private final PacketTable tableModel = new PacketTable();
    private final JTextArea breakdown = new JTextArea();
    private Analysis analysis;

    private Dashboard() {
        super("Network Traffic & Threat Analyzer");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(850, 520));
        setSize(1160, 680);
        setLocationRelativeTo(null);

        JPanel canvas = new JPanel(new BorderLayout(0, 14));
        canvas.setBackground(BASE);
        canvas.setBorder(BorderFactory.createEmptyBorder(20, 24, 12, 24));
        setContentPane(canvas);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JPanel heading = new JPanel(new BorderLayout(14, 0));
        heading.setOpaque(false);
        JLabel title = new JLabel("Network Traffic & Threat Analyzer", new SignalIcon(), SwingConstants.LEFT);
        title.setIconTextGap(14);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        heading.add(title);
        header.add(heading);
        header.add(Box.createVerticalStrut(16));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 4));
        controls.setBackground(PANEL);
        JLabel processing = new JLabel("Engine");
        processing.setLabelFor(mode);
        controls.add(processing);
        controls.add(mode);
        styleButton(open, true);
        styleButton(demo, false);
        styleButton(export, false);
        controls.add(open);
        controls.add(demo);
        controls.add(export);
        header.add(controls);
        header.add(Box.createVerticalStrut(12));
        JPanel metrics = new JPanel(new GridLayout(1, 3, 10, 0));
        metrics.setOpaque(false);
        metrics.add(metric("Total packets", total, CYAN));
        metrics.add(metric("Normal", normal, GREEN));
        metrics.add(metric("Suspicious", suspicious, AMBER));
        header.add(metrics);
        canvas.add(header, BorderLayout.NORTH);

        JTable table = new JTable(tableModel) {
            @Override public Component prepareRenderer(TableCellRenderer renderer, int row, int column) {
                Component cell = super.prepareRenderer(renderer, row, column);
                if (!isCellSelected(row, column)) {
                    cell.setBackground(row % 2 == 0 ? PANEL : STRIPE);
                    int field = convertColumnIndexToModel(column);
                    cell.setForeground(field == 6
                            ? ("Suspicious".equals(getValueAt(row, column)) ? AMBER : GREEN) : TEXT);
                }
                if (cell instanceof JLabel label && !hasFocus()) {
                    label.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                }
                return cell;
            }
        };
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(32);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.getTableHeader().setPreferredSize(new Dimension(0, 34));
        int[] widths = {65, 130, 130, 75, 80, 60, 100, 255, 230};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        JPanel packetPanel = new JPanel(new BorderLayout());
        JPanel packetTools = new JPanel(new BorderLayout());
        packetTools.setBackground(PANEL);
        packetTools.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        packetTools.add(summary, BorderLayout.CENTER);
        packetTools.add(onlyAlerts, BorderLayout.EAST);
        packetPanel.add(packetTools, BorderLayout.NORTH);
        packetPanel.add(new JScrollPane(table));
        breakdown.setEditable(false);
        breakdown.setLineWrap(true);
        breakdown.setWrapStyleWord(true);
        breakdown.setBackground(PANEL);
        breakdown.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        breakdown.setText("Open a capture or run the demo to see the traffic breakdown.");
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Packet results", packetPanel);
        tabs.addTab("Traffic summary", new JScrollPane(breakdown));
        canvas.add(tabs, BorderLayout.CENTER);
        status.setForeground(MUTED);
        canvas.add(status, BorderLayout.SOUTH);

        mode.setSelectedItem(Analysis.Mode.FORK_JOIN);
        export.setEnabled(false);
        demo.addActionListener(event -> analyze("Demo", () -> PacketCodec.generateSampleRecords(1000)));
        open.addActionListener(event -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setFileFilter(new FileNameExtensionFilter("Classic PCAP captures", "pcap"));
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                Path path = chooser.getSelectedFile().toPath();
                analyze(path.getFileName().toString(), () -> PacketCodec.loadFromPcap(path));
            }
        });
        onlyAlerts.addActionListener(event -> refreshTable());
        export.addActionListener(event -> exportCsv());
    }

    private void analyze(String name, Callable<List<PacketRecord>> source) {
        Analysis.Mode selected = (Analysis.Mode) mode.getSelectedItem();
        setBusy(true);
        status.setText("Analyzing " + name + "...");
        new SwingWorker<Analysis, Void>() {
            @Override protected Analysis doInBackground() throws Exception {
                return Analysis.run(source.call(), selected);
            }

            @Override protected void done() {
                try {
                    analysis = get();
                    var report = analysis.report();
                    summary.setText(name);
                    total.setText(String.format("%,d", report.getTotalProcessed()));
                    normal.setText(String.format("%,d", report.getNormalCount()));
                    suspicious.setText(String.format("%,d", report.getSuspiciousCount()));
                    status.setText(String.format("%s  |  Engine %.3f ms  |  Analysis %.3f ms",
                            analysis.engine(), analysis.processingMs(), analysis.totalMs()));
                    breakdown.setText(analysis.engine() + "\n" + analysis.note()
                            + "\n\nThreat categories\n" + counts("categories")
                            + "\nTransport protocols\n" + counts("protocols"));
                    breakdown.setCaretPosition(0);
                    refreshTable();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Analysis interrupted");
                } catch (ExecutionException e) {
                    status.setText("Analysis failed for " + name);
                    JOptionPane.showMessageDialog(Dashboard.this, e.getCause().toString(),
                            "Could not analyze capture", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private String counts(String group) {
        Map<String, Long> counts = analysis.report().getMergedResults().values().stream()
                .collect(Collectors.groupingBy(row -> group.equals("categories")
                        ? row.getCategory().getLabel()
                        : row.getPacket().transportProtocol().name(), Collectors.counting()));
        return counts.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "   " + entry.getValue() + "\n")
                .collect(Collectors.joining());
    }

    private void setBusy(boolean busy) {
        open.setEnabled(!busy);
        demo.setEnabled(!busy);
        mode.setEnabled(!busy);
        export.setEnabled(!busy && analysis != null);
    }

    private void refreshTable() {
        tableModel.rows = analysis == null ? List.of() : analysis.report().getMergedResults()
                .values().stream().filter(row -> !onlyAlerts.isSelected() || row.isSuspicious()).toList();
        tableModel.fireTableDataChanged();
    }

    private void exportCsv() {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("traffic-report.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path path = chooser.getSelectedFile().toPath();
        if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Replace " + path.getFileName() + "?",
                "Confirm overwrite", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        setBusy(true);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws IOException {
                analysis.report().exportCsvReport(path);
                return null;
            }

            @Override protected void done() {
                try {
                    get();
                    status.setText("Exported " + path);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    JOptionPane.showMessageDialog(Dashboard.this, e.getCause().toString(),
                            "CSV export failed", JOptionPane.ERROR_MESSAGE);
                } finally {
                    setBusy(false);
                }
            }
        }.execute();
    }

    private static final class PacketTable extends AbstractTableModel {
        private final String[] columns = {"Packet", "Source", "Destination", "Dst. port",
                "Protocol", "Bytes", "Result", "Category", "Evidence"};
        private List<AggregatedResult> rows = List.of();

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return columns.length; }
        @Override public String getColumnName(int column) { return columns[column]; }

        @Override public Class<?> getColumnClass(int column) {
            return switch (column) {
                case 0 -> Long.class;
                case 3, 5 -> Integer.class;
                default -> String.class;
            };
        }

        @Override public Object getValueAt(int rowIndex, int column) {
            AggregatedResult result = rows.get(rowIndex);
            PacketRecord p = result.getPacket();
            return switch (column) {
                case 0 -> p.sequenceNumber();
                case 1 -> address(p.sourceAddress());
                case 2 -> address(p.destinationAddress());
                case 3 -> p.destinationPort() < 0 ? null : p.destinationPort();
                case 4 -> p.transportProtocol().name();
                case 5 -> p.originalLength();
                case 6 -> result.isSuspicious() ? "Suspicious" : "Normal";
                case 7 -> result.getCategory().getLabel();
                case 8 -> result.getReasonDetails();
                default -> throw new IndexOutOfBoundsException(column);
            };
        }

        private static String address(InetAddress address) {
            return address == null ? "" : address.getHostAddress();
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> { applyTheme(); new Dashboard().setVisible(true); });
    }
}
