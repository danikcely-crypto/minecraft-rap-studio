package com.danikcely.mrs.core.project;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DawDocumentTest {
    @Test void createsAnEmptyDocumentWithMatchingTempo() {
        var document = DawDocument.empty("New beat");
        assertEquals(140, document.project().bpm());
        assertEquals(140, document.tempoMap().bpmAt(0));
    }
}
