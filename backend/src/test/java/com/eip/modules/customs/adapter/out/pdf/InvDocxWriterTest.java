package com.eip.modules.customs.adapter.out.pdf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InvDocxWriterTest {

    @Test
    @DisplayName("DOCX e um ZIP com as 3 entradas e XML escapado")
    void docxIsValidZip() throws IOException {
        byte[] bytes = new InvDocxWriter().title("Invoice <1> & \"Co\"")
                .table(List.of(List.of("A", "B"), List.of("x < y", "Tom & Jerry"))).build();
        List<String> names = new ArrayList<>();
        String document = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                names.add(e.getName());
                if (e.getName().equals("word/document.xml")) {
                    document = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        assertEquals(List.of("[Content_Types].xml", "_rels/.rels", "word/document.xml"), names);
        assertTrue(document.contains("<w:tbl>"));
        assertTrue(document.contains("Tom &amp; Jerry"));
        assertTrue(document.contains("Invoice &lt;1&gt; &amp; &quot;Co&quot;"));
        assertFalse(document.contains("Tom & Jerry"));
    }
}
