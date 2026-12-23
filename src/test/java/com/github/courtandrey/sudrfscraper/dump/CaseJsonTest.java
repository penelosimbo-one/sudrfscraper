package com.github.courtandrey.sudrfscraper.dump;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.courtandrey.sudrfscraper.dump.model.Case;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The fields of a result file: a library update once added the parser's own "formed" mark to them. */
class CaseJsonTest {
    @Test
    void aCaseIsWrittenWithTheseFieldsOnly() {
        Set<String> written = new TreeSet<>();
        new ObjectMapper().valueToTree(new Case()).fieldNames().forEachRemaining(written::add);
        assertEquals(new TreeSet<>(Set.of("caseNumber", "connectedLinks", "consideredBy", "cui", "decision",
                "endDate", "entryDate", "id", "instance", "judge", "links", "name", "names", "region",
                "resultDate", "sides", "steps", "text")), written);
    }
}
