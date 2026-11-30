package lab4;

import java.util.*;

public class PortfolioDP {
  static final int K = 3;          // число этапов
  static final int SC = 3;         // число сценариев
  static final double EPS = 1e-9;

  // параметры задачи
  static final double[] P = {25, 200, 100};  // размеры пакетов
  static final double[] R = {1, 14, 5};  // комиссии за пакет (д.е.)
  static final double[] MIN = {30, 150, 100};  // минимумы
  static final double[] START = {100, 800, 400, 600};  // ЦБ1, ЦБ2, Деп, Cash

  static final double[][][] MULT = new double[K][SC][3];  // коэффициент на этапе K сценария SC для актива i
  static final double[][] PROB = new double[K][SC];  // вероятность
  static final String[] SCENARIOS = {"Б", "Н", "Г"};
  static final String[] ASSET = {"ЦБ1", "ЦБ2", "депозит"};

  static Map<String, Double> memo = new HashMap<>();
  static Map<String, int[]> policy = new HashMap<>();

  public static void main(String[] args) {
    // замеры времени и памяти
    Runtime rt = Runtime.getRuntime();
    System.gc();
    long memBefore = rt.totalMemory() - rt.freeMemory();
    long startTime = System.nanoTime();

    fillData();
    double v1 = value(0, START);
    System.out.printf(Locale.US, "V1 = %.4f%n", v1);
    System.out.printf(Locale.US, "Доход = %.4f%n", v1 - 1900);
    System.out.println();

    long memAfter = rt.totalMemory() - rt.freeMemory();
    long endTime = System.nanoTime();

    System.out.printf(Locale.US, "Время value() = %.3f с%n", (endTime - startTime) / 1e9);
    System.out.printf(Locale.US, "Состояний в memo = %d%n", memo.size());
    System.out.printf(Locale.US, "Состояний в policy = %d%n", policy.size());
    System.out.printf(Locale.US, "Память до/после: %.1f МБ / %.1f МБ%n", memBefore / 1e6, memAfter / 1e6);
    System.out.println();
    printPolicy(0, START, "");
  }

  static void fillData() {
    PROB[0][0] = 0.6; MULT[0][0] = new double[]{1.20, 1.10, 1.07};
    PROB[0][1] = 0.3; MULT[0][1] = new double[]{1.05, 1.02, 1.03};
    PROB[0][2] = 0.1; MULT[0][2] = new double[]{0.80, 0.95, 1.00};
    PROB[1][0] = 0.3; MULT[1][0] = new double[]{1.40, 1.15, 1.01};
    PROB[1][1] = 0.2; MULT[1][1] = new double[]{1.05, 1.00, 1.00};
    PROB[1][2] = 0.5; MULT[1][2] = new double[]{0.60, 0.90, 1.00};
    PROB[2][0] = 0.4; MULT[2][0] = new double[]{1.15, 1.12, 1.05};
    PROB[2][1] = 0.4; MULT[2][1] = new double[]{1.05, 1.01, 1.01};
    PROB[2][2] = 0.2; MULT[2][2] = new double[]{0.70, 0.94, 1.00};
  }

  static double value(int stage, double[] s) {
    if (stage == K) return s[0] + s[1] + s[2] + s[3];

    // проверка, если состояние уже считали, возвращаем результат
    String key = key(stage, s);
    Double cached = memo.get(key);
    if (cached != null) return cached;

    double best = Double.NEGATIVE_INFINITY;
    int[] bestAct = null;

    // перебор действий
    for (int[] b : options(stage, s)) {
      double[] after = applyDeals(s, b);
      if (after[3] < -EPS) continue;
      boolean ok = true;

      // проверка ограничений
      for (int i = 0; i < 3; i++) if (after[i] < MIN[i] - EPS) { ok = false; break; }
      if (!ok) continue;

      // применяем сценарий, получаем состояние, рекурсивно вызываем value()б умножаем на вероятность, суммируем
      double val = 0;
      for (int sc = 0; sc < SC; sc++) {
        double[] next = nextState(after, stage, sc);
        val += PROB[stage][sc] * value(stage + 1, next);
      }

      if (val > best + 1e-12) { best = val; bestAct = b.clone(); }
    }
    memo.put(key, best);
    if (bestAct != null) policy.put(key, bestAct);
    return best;
  }

  // допустимые действия
  // возвращает все b = (b1, b2, b3)
  static List<int[]> options(int stage, double[] s) {
    List<int[]> res = new ArrayList<>();
    res.add(new int[]{0, 0, 0});

    int[] maxSell = new int[3];
    for (int i = 0; i < 3; i++) maxSell[i] = Math.max(0, (int) Math.floor((s[i] - MIN[i]) / P[i] + EPS));

    // одиночные сделки
    for (int i = 0; i < 3; i++) {
      for (int n = 1; n <= maxSell[i]; n++) {
        int[] a = new int[3]; a[i] = -n; res.add(a);
      }
      int maxBuy = (int) Math.floor(s[3] / (P[i] + R[i]) + EPS);
      for (int n = 1; n <= maxBuy; n++) {
        int[] a = new int[3]; a[i] = n; res.add(a);
      }
    }

    // пары (продать один, купить другой)
    for (int si = 0; si < 3; si++) {
      for (int ns = 1; ns <= maxSell[si]; ns++) {
        double cashAvail = s[3] + ns * (P[si] - R[si]);
        for (int bi = 0; bi < 3; bi++) {
          if (bi == si) continue;
          int maxBuy = (int) Math.floor(cashAvail / (P[bi] + R[bi]) + EPS);
          for (int nb = 1; nb <= maxBuy; nb++) {
            int[] a = new int[3]; a[si] = -ns; a[bi] = nb; res.add(a);
          }
        }
      }
    }

    // для этапа 1 добавляем комбинации
    if (stage == 0) {
      int maxBuy0 = (int) Math.floor(s[3] / (P[0] + R[0]) + EPS);
      int maxBuy1 = (int) Math.floor(s[3] / (P[1] + R[1]) + EPS);
      int maxBuy2 = (int) Math.floor(s[3] / (P[2] + R[2]) + EPS);

      for (int b1 = 0; b1 <= maxBuy0; b1++) {
        for (int b2 = 0; b2 <= maxBuy1; b2++) {
          for (int b3 = 0; b3 <= maxBuy2; b3++) {
            double spend = b1 * (P[0] + R[0]) + b2 * (P[1] + R[1]) + b3 * (P[2] + R[2]);
            if (spend > s[3] + EPS) continue;
            double remaining = s[3] - spend;
            if (remaining >= P[0] + R[0] - EPS) continue;
            res.add(new int[]{b1, b2, b3});
          }
        }
      }
    }
    return res;
  }

  static double[] applyDeals(double[] s, int[] b) {
    double[] x = {s[0], s[1], s[2]};
    double z = s[3];
    for (int i = 0; i < 3; i++) {
      if (b[i] > 0) {  // покупка
        double amount = b[i] * P[i];
        double comm = b[i] * R[i];
        x[i] += amount;
        z -= amount + comm;
      } else if (b[i] < 0) {  // продажа
        double amount = (-b[i]) * P[i];
        double comm = (-b[i]) * R[i];
        x[i] -= amount;
        z += amount - comm;
      }
    }
    return new double[]{x[0], x[1], x[2], z};
  }

  // применения сценария
  static double[] nextState(double[] after, int stage, int sc) {
    return new double[]{
      r4(after[0] * MULT[stage][sc][0]),
      r4(after[1] * MULT[stage][sc][1]),
      r4(after[2] * MULT[stage][sc][2]),
      r4(after[3])
    };
  }

  // округление до 4 знаков
  static double r4(double v) { return Math.round(v * 10000.0) / 10000.0; }

  // состояние в виде закодированной строки
  static String key(int stage, double[] s) {
    return stage + "|" + Math.round(s[0] * 10000) + "|" + Math.round(s[1] * 10000)
      + "|" + Math.round(s[2] * 10000) + "|" + Math.round(s[3] * 10000);
  }

  // форматирование
  static String fmt(double[] s) {
    return String.format(Locale.US, "(%.4f; %.4f; %.4f; %.4f)", s[0], s[1], s[2], s[3]);
  }

  static String actStr(int[] b) {
    List<String> parts = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      if (b[i] > 0) parts.add("купить " + b[i] + " пак. " + ASSET[i]);
      else if (b[i] < 0) parts.add("продать " + (-b[i]) + " пак. " + ASSET[i]);
    }
    return parts.isEmpty() ? "без сделок" : String.join(", ", parts);
  }

  // восстановление стратегии
  static void printPolicy(int stage, double[] s, String indent) {
    if (stage == K) {
      System.out.printf(Locale.US, "%sИтог: W = %.4f%n", indent, s[0] + s[1] + s[2] + s[3]);
      return;
    }
    String key = key(stage, s);
    int[] act = policy.get(key);
    System.out.printf(Locale.US, "%sЭтап %d: s = %s%n", indent, stage + 1, fmt(s));
    if (act == null) {
      System.out.println(indent + "  (нет допустимого действия)");
      return;
    }
    System.out.println(indent + "  действие: " + actStr(act));
    double[] after = applyDeals(s, act);
    for (int sc = 0; sc < SC; sc++) {
      double[] next = nextState(after, stage, sc);
      System.out.printf(Locale.US, "%s  -> сценарий %s (p=%.2f): %s%n", indent, SCENARIOS[sc], PROB[stage][sc], fmt(next));
      printPolicy(stage + 1, next, indent + "    ");
    }
  }
}