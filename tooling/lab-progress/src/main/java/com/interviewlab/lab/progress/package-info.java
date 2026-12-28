/**
 * Local learner progress store, mastery rules, and revision scheduling.
 *
 * <p>The store is a versioned JSON file (ADR-0004). The model records facts only; status and
 * revision dates are derived from those facts by {@link com.interviewlab.lab.progress.MasteryRules}.
 */
package com.interviewlab.lab.progress;
