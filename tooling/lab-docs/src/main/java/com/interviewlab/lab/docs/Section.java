package com.interviewlab.lab.docs;

/** The four parts of the portal. A page belongs to exactly one, decided by where it lives. */
enum Section {
  /** The root README, {@code CONTRIBUTING.md}, and the sitemap. */
  START,
  /** Everything under {@code curriculum/}. */
  LEARN,
  /** Everything under {@code docs/curriculum/}. */
  REFERENCE,
  /** The rest of {@code docs/}. */
  PROJECT
}
