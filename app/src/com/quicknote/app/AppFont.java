package com.quicknote.app;

/** Fonts to choose from. Names are stored in settings, so do not rename them. */
enum AppFont {
    SYSTEM("System default", null, false),
    INTER("Inter", "inter", true),
    OPEN_SANS("Open Sans", "open_sans", true),
    LATO("Lato", "lato", false),
    NUNITO("Nunito", "nunito", true),
    ATKINSON_HYPERLEGIBLE("Atkinson Hyperlegible", "atkinson_hyperlegible", false),
    LORA("Lora", "lora", true),
    BITTER("Bitter", "bitter", true),
    JETBRAINS_MONO("JetBrains Mono", "jetbrains_mono", true),
    IBM_PLEX_MONO("IBM Plex Mono", "ibm_plex_mono", false),
    SOURCE_CODE_PRO("Source Code Pro", "source_code_pro", true);

    final String label;
    /** File name in assets/fonts without the extension, or null for the phone's own font. */
    final String file;
    /** Variable fonts need their weight set: some default to a very thin one. */
    final boolean variable;

    AppFont(String label, String file, boolean variable) {
        this.label = label;
        this.file = file;
        this.variable = variable;
    }
}
