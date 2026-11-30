package lab4;

import java.util.*;

public class PortfolioDPTests {
  static int passed = 0;
  static int failed = 0;

  public static void main(String[] args) {
    System.out.println("Тесты\n");

    PortfolioDP.fillData();
    testZeroCash();
    testZeroIncome();
    testAllCashToCB1();
    testSingleEffectiveAsset();
    testNoTiesInSolution();
    testMultipleOptima();
    testIndependentBruteForce();

    System.out.printf("%n Итого: %d passed, %d failed %n", passed, failed);
    if (failed == 0) System.out.println("Все тесты прошли.");
  }

  // Сброс кэшей
  static void reset() {
    PortfolioDP.memo.clear();
    PortfolioDP.policy.clear();
  }

  static void checkEquals(String name, Object actual, Object expected) {
    boolean ok = Objects.equals(actual, expected);
    if (ok) passed++; else failed++;
    System.out.printf("[%s] %s%n", ok ? "PASS" : "FAIL", name);
    System.out.printf("       ожидалось: %s%n", expected);
    System.out.printf("       получено:  %s%n%n", actual);
  }

  static void checkClose(String name, double actual, double expected, double tol) {
    boolean ok = Math.abs(actual - expected) < tol;
    if (ok) passed++; else failed++;
    System.out.printf("[%s] %s%n", ok ? "PASS" : "FAIL", name);
    System.out.printf("       ожидалось: %.4f ± %.4f%n", expected, tol);
    System.out.printf("       получено:  %.4f%n%n", actual);
  }

  // ТЕСТ 1: нулевой объем свободных средств
  static void testZeroCash() {
    System.out.println("Тест 1: нулевой объём свободных средств");
    reset();
    double[] start = {100, 800, 400, 0};
    double v = PortfolioDP.value(0, start);
    double expected = 100 * 1.115 * 0.930 * 1.020 + 800 * 1.061 * 0.995 * 1.040 + 400 * 1.051 * 1.003 * 1.024;   // 1415.8899
    checkClose("V(0, (100,800,400,0)) — аналитическое ожидание", v, expected, 1.0);
  }

  // ТЕСТ 2: нулевые доходы
    static void testZeroIncome() {
    System.out.println("Тест 2: нулевые доходы всех активов");
    double[][][] saved = saveMULT();
    try {
      for (int k = 0; k < 3; k++)
        for (int j = 0; j < 3; j++)
          for (int i = 0; i < 3; i++)
            PortfolioDP.MULT[k][j][i] = 1.0;
      reset();
      double v = PortfolioDP.value(0, PortfolioDP.START);
      checkClose("V при нулевых доходах", v, 1900.0, 0.01);
    } finally {
      restoreMULT(saved);
    }
  }

  // ТЕСТ 3: все свободные д. е. в один актив
  static void testAllCashToCB1() {
    System.out.println("Тест 3: оптимально вложить весь cash в ЦБ1");
    reset();
    double v = PortfolioDP.value(0, PortfolioDP.START);
    int[] b = PortfolioDP.policy.get(PortfolioDP.key(0, PortfolioDP.START));
    checkEquals("Оптимальное действие на этапе 1",
      b == null ? "null" : "(" + b[0] + "," + b[1] + "," + b[2] + ")",
      "(23,0,0)");
    checkClose("V1(START)", v, 2033.9889, 0.1);
  }

  // ТЕСТ 4: только один актив эффективен
  static void testSingleEffectiveAsset() {
    System.out.println("Тест 4: только ЦБ1 приносит доход");
    double[][][] saved = saveMULT();
    try {
      for (int k = 0; k < 3; k++)
        for (int j = 0; j < 3; j++) {
          PortfolioDP.MULT[k][j][1] = 1.0;   // ЦБ2 не растёт
          PortfolioDP.MULT[k][j][2] = 1.0;   // Деп не растёт
        }
      reset();
      double v = PortfolioDP.value(0, PortfolioDP.START);
      int[] b = PortfolioDP.policy.get(PortfolioDP.key(0, PortfolioDP.START));
      boolean ok = (b != null && b[1] == 0 && b[2] == 0);
      boolean grew = (v > 1900.0);
      if (ok && grew) passed++; else failed++;
      System.out.printf("[%s] b* = %s, V = %.4f%n",
        (ok && grew) ? "PASS" : "FAIL",
        b == null ? "null" : Arrays.toString(b), v);
      System.out.printf("       ожидалось: b2=0, b3=0, V > 1900%n%n");
    } finally { restoreMULT(saved); }
  }

  // ТЕСТ 5: проверка отсутствия равнозначных оптимумов
  static void testNoTiesInSolution() {
    System.out.println("Тест 5: в реальной задаче нет равнозначных оптимумов");
    reset();
    double v1 = PortfolioDP.value(0, PortfolioDP.START);
    int[] bOpt = PortfolioDP.policy.get(PortfolioDP.key(0, PortfolioDP.START));

    double v23 = evaluateCandidate(new int[]{23, 0, 0});
    double v22 = evaluateCandidate(new int[]{22, 0, 0});
    double v19 = evaluateCandidate(new int[]{19, 0, 1});

    checkClose("V(b=(23,0,0))", v23, 2033.9889, 0.1);
    checkClose("V(b=(22,0,0))", v22, 2033.2617, 0.5);
    checkClose("V(b=(19,0,1))", v19, 2033.8723, 0.5);
    checkClose("V1(START)", v1, v23, 0.001);

    boolean noTie = (v23 > v22 + 0.01) && (v23 > v19 + 0.01);
    if (noTie) passed++; else failed++;
    System.out.printf("[%s] Оптимум (23,0,0) строго лучше остальных%n%n", noTie ? "PASS" : "FAIL");
  }

  // ТЕСТ 6: множественные оптимумы
  static void testMultipleOptima() {
    System.out.println("Тест 6: множественные оптимумы");
    double[] savedR = saveR();
    double[][][] saved = saveMULT();
    try {
      for (int i = 0; i < 3; i++) PortfolioDP.R[i] = 0;
      for (int k = 0; k < 3; k++)
        for (int j = 0; j < 3; j++)
          for (int i = 0; i < 3; i++)
            PortfolioDP.MULT[k][j][i] = 1.0;
      reset();
      double v = PortfolioDP.value(0, PortfolioDP.START);
      checkClose("V при R=0 и MULT=1", v, 1900.0, 0.01);

      double v0  = evaluateCandidate(new int[]{0, 0, 0});
      double v1  = evaluateCandidate(new int[]{1, 0, 0});
      double v23 = evaluateCandidate(new int[]{23, 0, 0});
      checkClose("V(b=(0,0,0))",  v0,  1900.0, 0.1);
      checkClose("V(b=(1,0,0))",  v1,  1900.0, 0.1);
      checkClose("V(b=(23,0,0))", v23, 1900.0, 0.1);
      System.out.println("       Все три варианта дают 1900 — множественные оптимумы подтверждены");
    } finally {
      restoreR(savedR);
      restoreMULT(saved);
    }
  }

  // Тест 7: независимый перебор на малом примере
  static void testIndependentBruteForce() {
    System.out.println("Тест 7: независимый перебор на малом примере");
    // Мини-задача: 2 актива, 1 этап, 2 сценария
    // Активы: ЦБ1 (старт 20, пакет 10), ЦБ2 (старт 40, пакет 20). Cash = 100. Комиссии = 0
    // Сценарий Б (p=0.5): ЦБ1 ×2.0, ЦБ2 ×1.0
    // Сценарий Г (p=0.5): ЦБ1 ×0.5, ЦБ2 ×1.0
    //
    // Аналитика: E[r_ЦБ1] = 0.5·2.0 + 0.5·0.5 = 1.25 > 1,
    //            E[r_ЦБ2] = 1.0 (нейтрально)
    // Оптимум: вложить всё в ЦБ1 → b1=10, b2=0, x1=120, x2=40, cash=0
    // E[W] = 0.5·(2·120 + 40 + 0) + 0.5·(0.5·120 + 40 + 0) = 140 + 50 = 190

    double bestBrute = Double.NEGATIVE_INFINITY;
    int bestB1 = -1, bestB2 = -1;
    for (int b1 = 0; b1 <= 10; b1++) {
      for (int b2 = 0; b2 <= 5; b2++) {
        if (b1 * 10 + b2 * 20 > 100) continue;
        double x1 = 20 + b1 * 10;
        double x2 = 40 + b2 * 20;
        double cash = 100 - b1 * 10 - b2 * 20;
        double val = 0.5 * (2.0 * x1 + x2 + cash) + 0.5 * (0.5 * x1 + x2 + cash);
        if (val > bestBrute) { bestBrute = val; bestB1 = b1; bestB2 = b2; }
      }
    }

    checkClose("Независимый перебор: max E[W]", bestBrute, 190.0, 0.01);
    checkEquals("Независимый перебор: argmax (b1, b2)", "(" + bestB1 + "," + bestB2 + ")", "(10,0)");
  }

  // Вспомогательные функции
  static double evaluateCandidate(int[] b) {
    PortfolioDP.memo.clear();
    PortfolioDP.policy.clear();
    double[] after = PortfolioDP.applyDeals(PortfolioDP.START, b);
    if (after[3] < -1e-9) return Double.NEGATIVE_INFINITY;
    for (int i = 0; i < 3; i++)
      if (after[i] < PortfolioDP.MIN[i] - 1e-9) return Double.NEGATIVE_INFINITY;
    double val = 0;
    for (int sc = 0; sc < 3; sc++) {
      double[] next = PortfolioDP.nextState(after, 0, sc);
      val += PortfolioDP.PROB[0][sc] * PortfolioDP.value(1, next);
    }
    return val;
  }

  static double[][][] saveMULT() {
    double[][][] saved = new double[3][3][3];
    for (int k = 0; k < 3; k++)
      for (int j = 0; j < 3; j++)
        for (int i = 0; i < 3; i++)
          saved[k][j][i] = PortfolioDP.MULT[k][j][i];
    return saved;
  }

  static void restoreMULT(double[][][] saved) {
    for (int k = 0; k < 3; k++)
      for (int j = 0; j < 3; j++)
        for (int i = 0; i < 3; i++)
          PortfolioDP.MULT[k][j][i] = saved[k][j][i];
  }

  static double[] saveR() {
    return PortfolioDP.R.clone();
  }

  static void restoreR(double[] saved) {
    for (int i = 0; i < 3; i++) PortfolioDP.R[i] = saved[i];
  }
}