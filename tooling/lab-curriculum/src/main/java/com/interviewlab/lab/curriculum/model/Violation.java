package com.interviewlab.lab.curriculum.model;

import java.nio.file.Path;

/** One problem found in the curriculum. {@code code} is a stable, grep-able identifier. */
public record Violation(String code, Path file, String message) {}
