package com.eip.support;

import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Teste de fumaça: confirma que o jqwik está operacional (100 iterações).
 */
class PropertyTestingSmokeTest {

    @Property(tries = 100)
    void somaEhComutativa(@ForAll int a, @ForAll int b) {
        assertThat(a + b).isEqualTo(b + a);
    }

    @Example
    void exemploSimples() {
        assertThat(1 + 1).isEqualTo(2);
    }
}
