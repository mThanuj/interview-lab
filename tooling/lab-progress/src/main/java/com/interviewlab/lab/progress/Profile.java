package com.interviewlab.lab.progress;

/** Which verification tier an attempt ran. Only {@link #FULL} decides completion. */
public enum Profile {
  QUICK,
  FULL,
  STRESS
}
