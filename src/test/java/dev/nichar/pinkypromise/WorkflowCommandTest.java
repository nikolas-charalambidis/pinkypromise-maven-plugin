/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 Nikolas Charalambidis
 */

package dev.nichar.pinkypromise;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WorkflowCommandTest {

    @Test
    void formatsAnAnnotationWithAFile() {
        assertThat(WorkflowCommand.format("error", "src/main/contract/plugin-contract.txt", 7, "Plugin contract",
            "param a.b: removed")).isEqualTo(
                "::error file=src/main/contract/plugin-contract.txt,line=7,title=Plugin contract::param a.b: removed");
    }

    @Test
    void formatsAnAnnotationWithoutAFile() {
        assertThat(WorkflowCommand.format("warning", null, 3, "T", "m")).isEqualTo("::warning title=T::m");
    }

    @Test
    void escapesTheMessageAndTheProperties() {
        assertThat(WorkflowCommand.format("notice", "a,b:c.txt", 1, "100% sure: yes, really", "50%\r\nnext"))
            .isEqualTo("::notice file=a%2Cb%3Ac.txt,line=1,title=100%25 sure%3A yes%2C really::50%25%0D%0Anext");
    }
}
