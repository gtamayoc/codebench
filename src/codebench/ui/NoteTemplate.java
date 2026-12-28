package codebench.ui;

import codebench.i18n.Texts;

/**
 * Plantillas de las notas nuevas: nombre base del archivo, etiqueta del menú «+» y texto inicial. Los textos están en
 * Messages y Messages_en, con las mismas claves. «En blanco» no tiene texto: el archivo se crea vacío.
 */
enum NoteTemplate {

    QUICK("nota-rapida", "onlicode.noteTplQuick", "onlicode.noteTplQuickText"),
    DOCS("documentacion-tecnica", "onlicode.noteTplDocs", "onlicode.noteTplDocsText"),
    NOTES("apuntes", "onlicode.noteTplNotes", "onlicode.noteTplNotesText"),
    BLANK("nueva-nota", "onlicode.noteTplBlank", null);

    final String baseName;
    private final String labelKey;
    private final String textKey;

    NoteTemplate(String baseName, String labelKey, String textKey) {
        this.baseName = baseName;
        this.labelKey = labelKey;
        this.textKey = textKey;
    }

    String label() {
        return Texts.get(labelKey);
    }

    /** Texto inicial del archivo, en el idioma actual. */
    String text() {
        return textKey == null ? "" : Texts.get(textKey);
    }

    /** Posición del cursor al abrir la nota: el final de la primera línea, que es el título. */
    int titleEnd() {
        String text = text();
        int end = text.indexOf('\n');
        return end < 0 ? text.length() : end;
    }
}
