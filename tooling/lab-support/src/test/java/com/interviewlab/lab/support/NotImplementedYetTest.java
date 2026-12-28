package com.interviewlab.lab.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotImplementedYetTest {

  @Test
  void isARuntimeExceptionWithAFixedMessage() {
    assertThat(new NotImplementedYet())
        .isInstanceOf(RuntimeException.class)
        .hasMessage("Not implemented yet: complete this exercise");
  }
}
