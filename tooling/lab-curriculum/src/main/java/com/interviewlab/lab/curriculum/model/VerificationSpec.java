package com.interviewlab.lab.curriculum.model;

import java.util.List;

/**
 * Verification metadata for one unit, read from {@code verification.yaml}. It records what the
 * provided tests cover and how strongly each claim is established. Unknown keys are rejected.
 */
public record VerificationSpec(
    int schemaVersion,
    String unit,
    List<InputDomain> inputDomain,
    List<Item> contracts,
    List<Item> partitions,
    List<Item> boundaries,
    List<Item> properties,
    List<Item> oracles,
    List<Item> failureScenarios,
    List<Item> stress,
    List<NegativeControl> negativeControls,
    Mutation mutation,
    List<String> limitations) {

  /** Allowed claim statuses: how a behaviour was verified. */
  public static final java.util.Set<String> STATUSES =
      java.util.Set.of("exhaustive", "tested", "sampled", "reasoned", "unverified");

  public VerificationSpec {
    inputDomain = orEmpty(inputDomain);
    contracts = orEmpty(contracts);
    partitions = orEmpty(partitions);
    boundaries = orEmpty(boundaries);
    properties = orEmpty(properties);
    oracles = orEmpty(oracles);
    failureScenarios = orEmpty(failureScenarios);
    stress = orEmpty(stress);
    negativeControls = orEmpty(negativeControls);
    limitations = orEmpty(limitations);
  }

  private static <T> List<T> orEmpty(List<T> values) {
    return values == null ? List.of() : values;
  }

  /** The input domain of one method. */
  public record InputDomain(String method, String valid, String invalid, String limits) {}

  /**
   * One verified claim. {@code tests} are {@code Class#method} references. An exhaustive claim
   * states its {@code bounds}. A sampled claim records the {@code seed} and number of {@code trials}
   * so the run can be reproduced.
   */
  public record Item(
      String id,
      String statement,
      String status,
      String bounds,
      Long seed,
      Integer trials,
      List<String> tests) {
    public Item {
      tests = tests == null ? List.of() : tests;
    }
  }

  /** A deliberately defective implementation the tests must reject. */
  public record NegativeControl(String id, String defect) {}

  /** Allowed mutation statuses. */
  public static final java.util.Set<String> MUTATION_STATUSES = java.util.Set.of("not-run", "run");

  /**
   * The latest mutation-testing result, or {@code not-run}. A run records when it happened, how
   * many mutants were generated, how many were killed, and the resulting score in percent.
   *
   * <p>{@code threshold} is the lowest score, in percent, that the unit's tests must reach in the CI
   * mutation job (G2), and {@code justification} says why that number is the right one. The
   * verification policy forbids arbitrary score targets, so the validator requires both: a number
   * with no reason is rejected.
   */
  public record Mutation(
      String tool,
      String status,
      String notes,
      String runAt,
      Integer total,
      Integer killed,
      Double score,
      Double threshold,
      String justification) {}
}
