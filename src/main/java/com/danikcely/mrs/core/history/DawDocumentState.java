package com.danikcely.mrs.core.history;

import com.danikcely.mrs.core.project.DawDocument;
import java.util.Objects;

/** Thread-safe current document reference shared by editor commands and views. */
public final class DawDocumentState {
    private DawDocument document;

    public DawDocumentState(DawDocument initialDocument) {
        document = Objects.requireNonNull(initialDocument, "initialDocument");
    }

    public synchronized DawDocument get() { return document; }

    synchronized void replace(DawDocument expected, DawDocument replacement) {
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(replacement, "replacement");
        if (document != expected && !document.equals(expected))
            throw new IllegalStateException("Document changed outside this command; refusing to overwrite newer edits.");
        document = replacement;
    }
}
