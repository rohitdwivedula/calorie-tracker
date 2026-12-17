package dev.rohit.labelaudit;

/**
 * Replaceable calculation over authoritative nutrition/rates/activities and the separate step
 * cache.
 */
public final class DailyExpenditure {
  // Allow label rounding; compare on the printed basis before scaling or combining foods.
  public static boolean conflictingMacros(double kcal, double protein, double carbs, double fat, double fiber) {
    return Double.isNaN(carbsForDigestion(kcal, protein, carbs, fat, fiber));
  }

  // Some labels include fiber in total carbohydrate. Try that interpretation only if
  // the reported macros would otherwise fail. NaN flags an unresolved conflict.
  static double carbsForDigestion(double kcal, double protein, double carbs, double fat, double fiber) {
    double limit = kcal + Math.max(10, kcal * 0.20);
    double otherEnergy = protein * 4 + fat * 9;
    if (otherEnergy + carbs * 4 <= limit) return carbs;
    if (fiber > 0 && fiber <= carbs && otherEnergy + (carbs - fiber) * 4 <= limit)
      return carbs - fiber;
    return Double.NaN;
  }

  public static final class Estimate {
    public final double resting, digestion, fallbackDigestion, extra, total;
    public final Double steps;
    public final boolean nutritionIncomplete, stepsIncomplete, legacy;

    public Estimate(
        double resting,
        double digestion,
        Double steps,
        double extra,
        boolean nutritionIncomplete,
        boolean stepsIncomplete,
        boolean legacy) {
      this(resting, digestion, steps, extra, nutritionIncomplete, stepsIncomplete, legacy, 0);
    }

    public Estimate(
        double resting,
        double digestion,
        Double steps,
        double extra,
        boolean nutritionIncomplete,
        boolean stepsIncomplete,
        boolean legacy,
        double fallbackDigestion) {
      this.fallbackDigestion = fallbackDigestion;
      this.resting = resting;
      this.digestion = digestion;
      this.steps = steps;
      this.extra = extra;
      this.nutritionIncomplete = nutritionIncomplete;
      this.stepsIncomplete = stepsIncomplete;
      this.legacy = legacy;
      total = resting + digestion + (steps == null ? 0 : steps) + extra;
    }

    public boolean incomplete() {
      return nutritionIncomplete || stepsIncomplete;
    }
  }

  public static Estimate calculate(
      double resting, Nutrients.Total food, Long steps, double extra, boolean stale) {
    return calculate(resting, food, steps, extra, stale, 0);
  }

  public static Estimate calculate(
      double resting,
      Nutrients.Total food,
      Long steps,
      double extra,
      boolean stale,
      double calorieOnlyKcal) {
    if (!Double.isFinite(calorieOnlyKcal) || calorieOnlyKcal < 0)
      throw new IllegalArgumentException("Invalid calorie-only energy");
    double fallback = calorieOnlyKcal * ExpenditureCoefficients.CALORIE_ONLY_TEF_FACTOR;
    double tef =
        food.values[1] * 4 * ExpenditureCoefficients.PROTEIN_TEF_FACTOR
            + food.values[2] * 4 * ExpenditureCoefficients.CARBOHYDRATE_TEF_FACTOR
            + food.values[3] * 9 * ExpenditureCoefficients.FAT_TEF_FACTOR;
    return new Estimate(
        resting,
        tef + fallback,
        steps == null ? null : steps / 1000.0 * ExpenditureCoefficients.KCAL_PER_1000_STEPS,
        extra,
        food.missing[1] || food.missing[2] || food.missing[3],
        steps == null || stale,
        false,
        fallback);
  }
}
