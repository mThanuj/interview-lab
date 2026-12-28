package com.interviewlab.lab.verify;

/** Counts per outcome, with the overall verdict. */
public record VerdictReport(Verdict verdict, int passed, int incomplete, int incorrect) {}
