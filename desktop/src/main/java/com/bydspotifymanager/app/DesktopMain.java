package com.bydspotifymanager.app;

import com.bydmultipatcher.abrp.CerenceLanguageConfig;
import java.awt.*;
import java.awt.event.*;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.prefs.Preferences;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Local desktop front end; patching always runs outside the Swing event thread. */
public final class DesktopMain {
    private final Preferences prefs = Preferences.userNodeForPackage(DesktopMain.class);
    private final JFrame frame = new JFrame("BYD Multi Patcher — Windows / PC");
    private final JComboBox<DesktopPatchService.Profile> profile = new JComboBox<>(DesktopPatchService.Profile.values());
    private final JTextField source = new JTextField(38), output = new JTextField(38);
    private final JComboBox<String> abi = new JComboBox<>(new String[]{"arm64-v8a", "armeabi-v7a", "x86_64", "x86"});
    private final JSpinner density = new JSpinner(new SpinnerNumberModel(320, 72, 1000, 1));
    private final JComboBox<String> language = new JComboBox<>(CerenceLanguageConfig.labels());
    private final JCheckBox nativeTts = check("Voix native BYD / Cerence", true), battery = check("Batterie BYD directe", true), dayNight = check("Jour / nuit automatique par défaut", true);
    private final JCheckBox noGooglePlay = check("Désactiver les intégrations Google Play Services", false);
    private final JCheckBox lightMap = check("Carte ABRP allégée (sans bâtiments 3D)", false);
    private final JCheckBox noAnalytics = check("Désactiver Firebase Analytics", false);
    private final JLabel googleSupport = new JLabel("Options Google / carte allégée : sélectionnez un bundle ABRP 7.1.12 ou 8.0.4 vérifié.");
    private final JCheckBox wazeNoGooglePlay = check("Compatibilité BYD sans Google Play Services", false);
    private final JLabel wazeGoogleSupport = new JLabel("Sélectionnez le bundle Waze 5.25.5.0 vérifié pour activer cette option.");
    private boolean wazeGoogleOptionsSupported;
    private boolean googleOptionsSupported;
    private boolean lightMapSupported;
    private int sourceCheckGeneration;
    private final javax.swing.Timer sourceCheckTimer = new javax.swing.Timer(500, e -> checkGoogleOptionsSource());
    private final JCheckBox secondary = check("Seconde application Spotify", false), layout = check("Interface BYD", true), left = check("Lecteur à gauche", false), resume = check("Reprise automatique", true), badge = check("Badge sur l’icône", false);
    private final JCheckBox right = check("Panneau à droite", false), landscape = check("Conserver le paysage", true), ev = check("Fonctions électriques / CCS2 (version testée)", false), noMic = check("Masquer le bouton microphone", true);
    private final JCheckBox optimise = check("Optimiser le démarrage", true);
    private final JTextField appName = new JTextField("SpotifyPlus", 18);
    private final JSpinner scale = new JSpinner(new SpinnerNumberModel(1.4, 0.5, 3.0, 0.1)), hue = new JSpinner(new SpinnerNumberModel(0, 0, 360, 1));
    private final JComboBox<DesktopPatchService.FontPreset> font = new JComboBox<>(DesktopPatchService.FontPreset.values());
    private final CardLayout optionCards = new CardLayout();
    private final JPanel options = new JPanel(optionCards);
    private final JTextArea log = new JTextArea(13, 72);
    private final JButton patch = new JButton("Créer les APK patchés");
    private final JProgressBar progress = new JProgressBar();
    private final JLabel state = new JLabel("Choisissez le bundle APKM original et un dossier de sortie.");
    private final List<JComponent> inputs = new ArrayList<>();
    private boolean busy;

    public static void main(String[] args) {
        if (Arrays.asList(args).contains("--version")) {
            System.out.println("BYD Multi Patcher Desktop 2.0 / Java " + System.getProperty("java.version"));
            return;
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("BYD Multi Patcher nécessite une session graphique.");
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) { }
            DesktopMain app = new DesktopMain();
            if (Arrays.asList(args).contains("--smoke-ui")) {
                app.frame.pack();
                app.profile.setSelectedItem(DesktopPatchService.Profile.SPOTIFY_89);
                app.profile.setSelectedItem(DesktopPatchService.Profile.SPOTIFY_91);
                app.profile.setSelectedItem(DesktopPatchService.Profile.WAZE);
                app.profile.setSelectedItem(DesktopPatchService.Profile.ABRP);
                if (!app.settings().cerenceLanguageTag.equals(CerenceLanguageConfig.tags()[app.language.getSelectedIndex()])) throw new AssertionError("Cerence language selection");
                app.noGooglePlay.setSelected(true); app.noAnalytics.setSelected(false);
                if (!app.settings().disableGooglePlayServices || app.settings().disableGoogleAnalytics) throw new AssertionError("Independent Google options");
                app.noGooglePlay.setSelected(false); app.noAnalytics.setSelected(true);
                if (app.settings().disableGooglePlayServices || !app.settings().disableGoogleAnalytics) throw new AssertionError("Independent Analytics option");
                app.noAnalytics.setSelected(false);
                app.lightMap.setSelected(true);
                if (!app.settings().lightMap || app.settings().disableGooglePlayServices || app.settings().disableGoogleAnalytics) throw new AssertionError("Independent light map option");
                app.googleOptionsSupported = true; app.lightMapSupported = true; app.updateGoogleOptionControls();
                if (!app.lightMap.isEnabled()) throw new AssertionError("Verified light map option disabled");
                app.setBusy(true);
                if (app.lightMap.isEnabled()) throw new AssertionError("Light map remains active during patch");
                app.setBusy(false);
                if (!app.lightMap.isEnabled()) throw new AssertionError("Light map option not restored");
                app.googleOptionsSupported = false; app.lightMapSupported = false; app.updateGoogleOptionControls();
                if (app.lightMap.isEnabled()) throw new AssertionError("Unverified light map option enabled");
                app.profile.setSelectedItem(DesktopPatchService.Profile.WAZE);
                if (app.settings().lightMap) throw new AssertionError("Light map leaked into Waze");
                app.wazeNoGooglePlay.setSelected(true);
                app.noGooglePlay.setSelected(false); app.noAnalytics.setSelected(true);
                if (!app.settings().disableGooglePlayServices || app.settings().disableGoogleAnalytics) throw new AssertionError("Waze Google option scope");
                app.wazeGoogleOptionsSupported = true; app.updateGoogleOptionControls();
                if (!app.wazeNoGooglePlay.isEnabled()) throw new AssertionError("Verified Waze option disabled");
                app.setBusy(true);
                for (JComponent input : app.inputs) if (input.isEnabled()) throw new AssertionError("Input remains active during patch");
                app.setBusy(false);
                if (!app.wazeNoGooglePlay.isEnabled()) throw new AssertionError("Verified Waze option not restored");
                app.wazeGoogleOptionsSupported = false; app.updateGoogleOptionControls();
                if (app.wazeNoGooglePlay.isEnabled()) throw new AssertionError("Unverified Waze option enabled");
                app.profile.setSelectedItem(DesktopPatchService.Profile.SPOTIFY_91);
                if (app.settings().disableGooglePlayServices || app.settings().disableGoogleAnalytics || app.settings().lightMap) throw new AssertionError("ABRP options leaked into Spotify");
                app.sourceCheckTimer.stop();
                app.sourceCheckGeneration++;
                app.frame.dispose();
                System.out.println("UI_SMOKE_OK");
            } else app.show();
        });
    }

    private static JCheckBox check(String text, boolean selected) { return new JCheckBox(text, selected); }
    private static JPanel row(Component... components) {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
        for (Component component : components) panel.add(component);
        return panel;
    }
    private static JPanel column() {
        JPanel panel = new JPanel(); panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS)); return panel;
    }

    private DesktopMain() {
        profile.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focus) {
                String label = value == DesktopPatchService.Profile.ABRP ? "ABRP " + AbrpVersionProfile.SUPPORTED_LABEL : value == DesktopPatchService.Profile.WAZE ? "Waze" : value == DesktopPatchService.Profile.SPOTIFY_89 ? "Spotify 8.9" : "Spotify 9.1";
                return super.getListCellRendererComponent(list, label, index, selected, focus);
            }
        });
        JPanel top = column();
        top.add(row(new JLabel("Application :"), profile));
        JButton browseSource = new JButton("Parcourir…"), browseOutput = new JButton("Parcourir…");
        top.add(row(new JLabel("Bundle APKM original :"), source, browseSource));
        top.add(row(new JLabel("Dossier de sortie :"), output, browseOutput));
        top.add(row(new JLabel("Architecture BYD :"), abi, new JLabel("Densité écran :"), density, new JLabel("dpi")));
        JPanel abrp = column(); abrp.add(row(nativeTts, new JLabel("Langue Cerence :"), language)); abrp.add(row(battery, dayNight));
        abrp.add(row(lightMap));
        abrp.add(row(new JLabel("Style ABRP standard uniquement ; perspective et guidage conservés.")));
        abrp.add(row(new JLabel("Styles satellite/personnalisés inchangés. Gain de fluidité à mesurer sur la voiture.")));
        abrp.add(row(noGooglePlay)); abrp.add(row(noAnalytics)); abrp.add(row(googleSupport));
        abrp.add(row(new JLabel("Play Services : push Firebase, connexion Google native, achats Play et scanner Google désactivés.")));
        abrp.add(row(new JLabel("Compte ABRP, navigation et fonctions BYD conservés. Analytics est indépendant. SDK Google conservés.")));
        options.add(abrp, "ABRP");
        // Shared controls are displayed above both Spotify cards.
        JPanel commonSpotify = column(); commonSpotify.add(row(secondary, new JLabel("Nom :"), appName)); commonSpotify.add(row(resume, badge, new JLabel("Teinte :"), hue));
        JPanel s91 = column(); s91.add(row(layout, left, new JLabel("Échelle :"), scale, optimise));
        JPanel s89 = column(); s89.add(row(new JLabel("Police :"), font, right, landscape));
        JPanel spotifyCards = new JPanel(new CardLayout()); spotifyCards.add(s91, "SPOTIFY_91"); spotifyCards.add(s89, "SPOTIFY_89");
        JPanel spotify = column(); spotify.add(commonSpotify); spotify.add(spotifyCards); options.add(spotify, "SPOTIFY");
        JPanel waze = column(); waze.add(row(ev, noMic));
        waze.add(row(wazeNoGooglePlay));
        waze.add(row(wazeGoogleSupport));
        waze.add(row(new JLabel("Désactive : connexion Google native, push Firebase et identifiant publicitaire Google.")));
        waze.add(row(new JLabel("Firebase partagé et contrôles d’intégrité serveur conservés. SDK Google conservés.")));
        waze.add(row(new JLabel("Waze 5.25.5.0 : localisation Android native, sans Google Play Services pour le GPS.")));
        waze.add(row(new JLabel("Le GPS Android et les autorisations de localisation doivent rester activés.")));
        options.add(waze, "WAZE");
        options.setBorder(BorderFactory.createTitledBorder("Options du patch")); top.add(options);
        top.add(row(new JLabel("Les voix Cerence doivent être installées dans la voiture. ABRP conserve sa langue de guidage.")));
        log.setEditable(false); log.setLineWrap(true); log.setWrapStyleWord(true);
        progress.setStringPainted(false);
        JPanel bottom = column(); bottom.add(state); bottom.add(progress); bottom.add(row(patch));
        JPanel root = new JPanel(new BorderLayout(8,8)); root.setBorder(BorderFactory.createEmptyBorder(12,12,12,12)); root.add(top, BorderLayout.NORTH); root.add(new JScrollPane(log), BorderLayout.CENTER); root.add(bottom, BorderLayout.SOUTH);
        frame.setContentPane(root); frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() { @Override public void windowClosing(WindowEvent e) {
            if (!busy || JOptionPane.showConfirmDialog(frame, "Un patch est en cours. Quitter interrompra la création des fichiers. Quitter ?", "Patch en cours", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) frame.dispose();
            if (!frame.isDisplayable()) System.exit(0);
        }});
        collectInputs(top); inputs.add(patch);
        restore();
        sourceCheckTimer.setRepeats(false);
        source.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            private void changed() {
                sourceCheckGeneration++;
                googleOptionsSupported = false; lightMapSupported = false;
                wazeGoogleOptionsSupported = false;
                updateGoogleOptionControls();
                googleSupport.setText("Options Google / carte allégée : vérification du bundle ABRP…");
                wazeGoogleSupport.setText("Compatibilité BYD : vérification du bundle Waze…");
                sourceCheckTimer.restart();
            }
        });
        sourceCheckTimer.start();
        profile.addActionListener(e -> { updateOptions(spotifyCards); });
        nativeTts.addActionListener(e -> language.setEnabled(!busy && nativeTts.isSelected()));
        browseSource.addActionListener(e -> chooseSource()); browseOutput.addActionListener(e -> chooseOutput());
        patch.addActionListener(e -> startPatch()); updateOptions(spotifyCards);
    }

    private void updateGoogleOptionControls() {
        noGooglePlay.setEnabled(!busy && googleOptionsSupported);
        noAnalytics.setEnabled(!busy && googleOptionsSupported);
        lightMap.setEnabled(!busy && lightMapSupported);
        wazeNoGooglePlay.setEnabled(!busy && wazeGoogleOptionsSupported);
    }
    private void checkGoogleOptionsSource() {
        if (profile.getSelectedItem() == DesktopPatchService.Profile.WAZE) {
            checkWazeGoogleOptionsSource();
            return;
        }
        if (profile.getSelectedItem() != DesktopPatchService.Profile.ABRP) return;
        final String filename = source.getText().trim();
        final int generation = sourceCheckGeneration;
        if (filename.isEmpty()) {
            googleSupport.setText("Options Google / carte allégée : sélectionnez un bundle ABRP 7.1.12 ou 8.0.4 vérifié.");
            return;
        }
        new SwingWorker<AbrpSourceValidator.Validation, Void>() {
            @Override protected AbrpSourceValidator.Validation doInBackground() throws Exception {
                Path path = Path.of(filename);
                return Files.isRegularFile(path) ? AbrpSourceValidator.validateSource(path.toFile()) : null;
            }
            @Override protected void done() {
                if (generation != sourceCheckGeneration) return;
                try {
                    AbrpSourceValidator.Validation validation = get();
                    boolean ok = validation != null && validation.ok;
                    googleOptionsSupported = ok && AbrpGoogleHermesPatch.supports(validation.profile);
                    lightMapSupported = ok && AbrpPerformanceHermesPatch.supports(validation.profile);
                    if (ok && !googleOptionsSupported) { noGooglePlay.setSelected(false); noAnalytics.setSelected(false); }
                    if (ok && !lightMapSupported) { lightMap.setSelected(false); prefs.putBoolean("option_abrp_light_map", false); }
                    if (ok && !googleOptionsSupported) {
                        googleSupport.setText("Options Google et carte allégée indisponibles pour ABRP " + validation.profile.versionName + " ; choix désactivés.");
                    } else if (ok && !lightMapSupported) {
                        googleSupport.setText("Options Google disponibles pour ABRP " + validation.profile.versionName
                                + " ; carte allégée : ABRP 7.1.12 uniquement (ABRP 8.0.4 a sa propre option de carte basse définition).");
                    } else googleSupport.setText(googleOptionsSupported ? "Options Google et carte allégée disponibles pour ABRP " + validation.profile.versionName + "." : "Options Google / carte allégée : un bundle ABRP 7.1.12 ou 8.0.4 vérifié est nécessaire.");
                } catch (Exception failure) {
                    googleOptionsSupported = false; lightMapSupported = false;
                    googleSupport.setText("Options Google / carte allégée : le bundle ABRP n’a pas pu être vérifié.");
                }
                updateGoogleOptionControls();
            }
        }.execute();
    }

    private void checkWazeGoogleOptionsSource() {
        final String filename = source.getText().trim();
        final int generation = sourceCheckGeneration;
        if (filename.isEmpty()) {
            wazeGoogleOptionsSupported = false;
            wazeNoGooglePlay.setSelected(false);
            wazeGoogleSupport.setText("Sélectionnez le bundle Waze 5.25.5.0 vérifié pour activer cette option.");
            updateGoogleOptionControls();
            return;
        }
        new SwingWorker<WazePatchEngine.Validation, Void>() {
            @Override protected WazePatchEngine.Validation doInBackground() throws Exception {
                Path path = Path.of(filename);
                return Files.isRegularFile(path) ? WazePatchEngine.validateSource(path.toFile()) : null;
            }
            @Override protected void done() {
                if (generation != sourceCheckGeneration) return;
                try {
                    WazePatchEngine.Validation validation = get();
                    wazeGoogleOptionsSupported = validation != null && validation.ok && validation.tested
                            && validation.exactPatchProfile
                            && BuildConfigData.WAZE_LATEST_VERSION.equals(validation.versionName)
                            && validation.versionCode == BuildConfigData.WAZE_LATEST_VERSION_CODE;
                    wazeGoogleSupport.setText(wazeGoogleOptionsSupported
                            ? "Compatibilité BYD disponible pour Waze 5.25.5.0."
                            : "Option indisponible : le bundle Waze 5.25.5.0 vérifié est nécessaire.");
                } catch (Exception failure) {
                    wazeGoogleOptionsSupported = false;
                    wazeGoogleSupport.setText("Compatibilité BYD : le bundle Waze n’a pas pu être vérifié.");
                }
                if (!wazeGoogleOptionsSupported) wazeNoGooglePlay.setSelected(false);
                updateGoogleOptionControls();
            }
        }.execute();
    }

    private void show() { frame.pack(); frame.setMinimumSize(new Dimension(900,650)); frame.setLocationRelativeTo(null); frame.setVisible(true); }
    private void collectInputs(Container parent) { for (Component c : parent.getComponents()) {
        if (c instanceof JTextField || c instanceof JComboBox || c instanceof JSpinner || c instanceof AbstractButton) inputs.add((JComponent)c);
        else if (c instanceof Container) collectInputs((Container)c);
    }}
    private void updateOptions(JPanel spotifyCards) {
        DesktopPatchService.Profile p = (DesktopPatchService.Profile)profile.getSelectedItem();
        sourceCheckGeneration++;
        googleOptionsSupported = false; lightMapSupported = false;
        wazeGoogleOptionsSupported = false;
        if (p == DesktopPatchService.Profile.ABRP || p == DesktopPatchService.Profile.WAZE) sourceCheckTimer.restart();
        else sourceCheckTimer.stop();
        optionCards.show(options, p == DesktopPatchService.Profile.ABRP ? "ABRP" : p == DesktopPatchService.Profile.WAZE ? "WAZE" : "SPOTIFY");
        ((CardLayout)spotifyCards.getLayout()).show(spotifyCards, p.name());
        language.setEnabled(!busy && nativeTts.isSelected());
        updateGoogleOptionControls();
    }
    private void chooseSource() {
        JFileChooser chooser = new JFileChooser(); chooser.setFileFilter(new FileNameExtensionFilter("Bundles Android (.apkm, .apks, .zip)", "apkm", "apks", "zip"));
        if (!source.getText().isBlank()) chooser.setSelectedFile(new java.io.File(source.getText()));
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) source.setText(chooser.getSelectedFile().getAbsolutePath());
    }
    private void chooseOutput() {
        JFileChooser chooser = new JFileChooser(); chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (!output.getText().isBlank()) chooser.setSelectedFile(new java.io.File(output.getText()));
        if (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) output.setText(chooser.getSelectedFile().getAbsolutePath());
    }
    private DesktopPatchService.Options settings() {
        var o = new DesktopPatchService.Options(); o.targetAbi = (String)abi.getSelectedItem(); o.densityDpi = ((Number)density.getValue()).intValue();
        o.nativeBydTts=nativeTts.isSelected(); o.directBydBattery=battery.isSelected(); o.autoDayNightDefault=dayNight.isSelected(); o.cerenceLanguageTag=CerenceLanguageConfig.tags()[language.getSelectedIndex()];
        DesktopPatchService.Profile selectedProfile = (DesktopPatchService.Profile) profile.getSelectedItem();
        o.disableGooglePlayServices = selectedProfile == DesktopPatchService.Profile.WAZE ? wazeNoGooglePlay.isSelected()
                : selectedProfile == DesktopPatchService.Profile.ABRP && noGooglePlay.isSelected();
        o.disableGoogleAnalytics = selectedProfile == DesktopPatchService.Profile.ABRP && noAnalytics.isSelected();
        o.lightMap = selectedProfile == DesktopPatchService.Profile.ABRP && lightMap.isSelected();
        o.optimise=optimise.isSelected(); o.secondary=secondary.isSelected(); o.appName=appName.getText().trim(); o.scaleFactor=((Number)scale.getValue()).floatValue(); o.bydLayout=layout.isSelected(); o.playerLeft=left.isSelected(); o.autoResume=resume.isSelected(); o.iconBadge=badge.isSelected(); o.iconHue=((Number)hue.getValue()).intValue();
        o.fontPreset=(DesktopPatchService.FontPreset)font.getSelectedItem(); o.rightPanel=right.isSelected(); o.preventPortrait=landscape.isSelected(); o.enableEvFeatures=ev.isSelected(); o.removeMicrophoneButton=noMic.isSelected(); return o;
    }
    private void startPatch() {
        final Path input, destination; final DesktopPatchService.Options selected;
        try {
            if (source.getText().isBlank() || output.getText().isBlank()) throw new IllegalArgumentException("Sélectionnez le bundle APKM original et le dossier de sortie.");
            input=Path.of(source.getText().trim()).toAbsolutePath(); destination=Path.of(output.getText().trim()).toAbsolutePath();
            if (!Files.isRegularFile(input)) throw new IllegalArgumentException("Le fichier source est introuvable.");
            if (Files.exists(destination) && !Files.isDirectory(destination)) throw new IllegalArgumentException("La sortie doit être un dossier.");
            if (profile.getSelectedItem() == DesktopPatchService.Profile.ABRP
                    && ((noGooglePlay.isSelected() || noAnalytics.isSelected()) && !googleOptionsSupported
                    || lightMap.isSelected() && !lightMapSupported)) {
                throw new IllegalArgumentException("Attendez la vérification du bundle ABRP 7.1.12 ou 8.0.4 avant d’utiliser les options Google (carte allégée : 7.1.12 uniquement).");
            }
            if (profile.getSelectedItem() == DesktopPatchService.Profile.WAZE
                    && wazeNoGooglePlay.isSelected() && !wazeGoogleOptionsSupported) {
                throw new IllegalArgumentException("Attendez la vérification du bundle Waze 5.25.5.0 avant d’utiliser la compatibilité BYD.");
            }
            density.commitEdit(); scale.commitEdit(); hue.commitEdit(); selected=settings();
        } catch (Exception error) { JOptionPane.showMessageDialog(frame, error.getMessage(), "Paramètres invalides", JOptionPane.ERROR_MESSAGE); return; }
        DesktopPatchService.Profile selectedProfile = (DesktopPatchService.Profile)profile.getSelectedItem(); save(); setBusy(true); log.setText(""); state.setText("Création du patch…");
        new SwingWorker<DesktopPatchService.Result,String>() {
            @Override protected DesktopPatchService.Result doInBackground() throws Exception {
                return new DesktopPatchService().patch(input,destination,selectedProfile,selected, message -> publish(message));
            }
            @Override protected void process(List<String> messages) { for(String message:messages) append(message); }
            @Override protected void done() {
                setBusy(false);
                try { var result=get(); append("Terminé : " + result.directory); append("Archive : " + result.archive); append("Certificat SHA-256 : " + result.certificateSha256); state.setText("Patch terminé. Transférez tous les APK générés ensemble vers la voiture."); }
                catch (Exception failure) { Throwable cause=failure.getCause()==null?failure:failure.getCause(); state.setText("Échec du patch. Consultez le journal."); append("ERREUR : " + cause.getMessage()); StringWriter trace=new StringWriter(); cause.printStackTrace(new PrintWriter(trace)); append(trace.toString()); JOptionPane.showMessageDialog(frame, cause.getMessage(), "Échec du patch", JOptionPane.ERROR_MESSAGE); }
            }
        }.execute();
    }
    private void setBusy(boolean working) { busy=working; for(JComponent input:inputs) input.setEnabled(!working); language.setEnabled(!working && nativeTts.isSelected()); updateGoogleOptionControls(); progress.setIndeterminate(working); }
    private void append(String message) { log.append(String.valueOf(message)+System.lineSeparator()); log.setCaretPosition(log.getDocument().getLength()); }
    private void restore() {
        try { profile.setSelectedItem(DesktopPatchService.Profile.valueOf(prefs.get("profile","ABRP"))); } catch(IllegalArgumentException ignored) { }
        source.setText(prefs.get("source","")); output.setText(prefs.get("output","")); abi.setSelectedItem(prefs.get("abi","arm64-v8a"));
        density.setValue(Math.max(72,Math.min(1000,prefs.getInt("density",320))));
        String tag=prefs.get("cerence_language",CerenceLanguageConfig.DEFAULT_TAG); String[] tags=CerenceLanguageConfig.tags(); for(int i=0;i<tags.length;i++) if(tags[i].equals(tag)) language.setSelectedIndex(i);
        JCheckBox[] boxes=checks(); for(int i=0;i<boxes.length;i++) boxes[i].setSelected(prefs.getBoolean("option_"+CHECK_KEYS[i],boxes[i].isSelected()));
        appName.setText(prefs.get("app_name","SpotifyPlus")); scale.setValue(Math.max(0.5,Math.min(3.0,prefs.getDouble("scale",1.4)))); hue.setValue(Math.max(0,Math.min(360,prefs.getInt("hue",0))));
        try { font.setSelectedItem(DesktopPatchService.FontPreset.valueOf(prefs.get("font","MODERATE"))); } catch(IllegalArgumentException ignored) { }
    }
    private static final String[] CHECK_KEYS={"native_tts","battery","day_night","secondary","layout","left","resume","badge","right","landscape","ev","no_mic","optimise","disable_google_play_services","disable_google_analytics","waze_disable_google_play_services","abrp_light_map"};
    private JCheckBox[] checks() { return new JCheckBox[]{nativeTts,battery,dayNight,secondary,layout,left,resume,badge,right,landscape,ev,noMic,optimise,noGooglePlay,noAnalytics,wazeNoGooglePlay,lightMap}; }
    private void save() {
        prefs.put("profile",((DesktopPatchService.Profile)profile.getSelectedItem()).name()); prefs.put("source",source.getText()); prefs.put("output",output.getText()); prefs.put("abi",(String)abi.getSelectedItem()); prefs.putInt("density",((Number)density.getValue()).intValue()); prefs.put("cerence_language",CerenceLanguageConfig.tags()[language.getSelectedIndex()]);
        JCheckBox[] boxes=checks(); for(int i=0;i<boxes.length;i++) prefs.putBoolean("option_"+CHECK_KEYS[i],boxes[i].isSelected());
        prefs.put("app_name",appName.getText()); prefs.putDouble("scale",((Number)scale.getValue()).doubleValue()); prefs.putInt("hue",((Number)hue.getValue()).intValue()); prefs.put("font",((DesktopPatchService.FontPreset)font.getSelectedItem()).name());
    }
}
