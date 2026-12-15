package lab3;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class Plot {
  static final double[] MIN_PT = {1.5, 0.5, 1.0};

  // фиксированные углы проекции
  static final double AZ = Math.toRadians(35); // поворот вокруг Z
  static final double EL = Math.toRadians(22); // наклон

  public static void showAndSave() {
    int W3 = 900, H3 = 700;
    int W2 = 750, H2 = 520;

    BufferedImage img3d = render(W3, H3, g -> paint3D(g, W3, H3));
    BufferedImage img2d = render(W2, H2, g -> paint2D(g, W2, H2));

    saveImage(img3d, "lab3/img/lagrange_3d.png");
    saveImage(img2d, "lab3/img/lagrange_2d.png");

    SwingUtilities.invokeLater(() -> {
      JFrame f3 = new JFrame("Метод Лагранжа 3D");
      f3.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
      f3.add(new ImagePanel(img3d));
      f3.setSize(W3, H3);
      f3.setLocation(60, 60);
      f3.setVisible(true);

      JFrame f2 = new JFrame("Метод Лагранжа f(t) вдоль прямой");
      f2.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
      f2.add(new ImagePanel(img2d));
      f2.setSize(W2, H2);
      f2.setLocation(W3 + 100, 120);
      f2.setVisible(true);
    });
  }

  interface PaintOp { void paint(Graphics2D g); }

  static BufferedImage render(int w, int h, PaintOp op) {
    BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = img.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    op.paint(g);
    g.dispose();
    return img;
  }

  static void saveImage(BufferedImage img, String path) {
    try {
      File f = new File(path);
      if (f.getParentFile() != null) f.getParentFile().mkdirs();
      ImageIO.write(img, "png", f);
      System.out.println("Сохранено: " + f.getAbsolutePath());
    } catch (IOException e) {
      System.out.println("Не удалось сохранить " + path + ": " + e.getMessage());
    }
  }

  static class ImagePanel extends JPanel {
    final BufferedImage img;
    ImagePanel(BufferedImage img) { this.img = img; }
    @Override protected void paintComponent(Graphics g) {
      super.paintComponent(g);
      g.drawImage(img, 0, 0, null);
    }
  }

  // проекция 3D
  static double[] project(double x, double y, double z) {
    double ca = Math.cos(AZ), sa = Math.sin(AZ);
    double ce = Math.cos(EL), se = Math.sin(EL);
    double X = x * ca - y * sa;
    double Y = x * sa + y * ca;
    double Z = z;
    double Y2 = Y * ce - Z * se;
    double Z2 = Y * se + Z * ce;
    return new double[]{X, Z2, Y2};
  }

  static double[] toScreen(double x, double y, double z, double scale, double cx, double cy) {
    double[] p = project(x, y, z);
    return new double[]{cx + scale * p[0], cy - scale * p[1]};
  }

  // отрезок для 3D-сцены
  static class Seg {
    final double x1, y1, z1, x2, y2, z2;
    final Color c;
    final float w;
    Seg(double x1, double y1, double z1, double x2, double y2, double z2, Color c, float w) {
      this.x1 = x1; this.y1 = y1; this.z1 = z1;
      this.x2 = x2; this.y2 = y2; this.z2 = z2;
      this.c = c; this.w = w;
    }
    double depth() {
      return 0.5 * (project(x1, y1, z1)[2] + project(x2, y2, z2)[2]);
    }
  }

  interface Param { double[] p(double u, double v); }

  // сетка на плоскости, заданной параметрически
  static void addPlane(List<Seg> segs, Param P, double u0, double u1, double v0, double v1, int n, Color c) {
    for (int i = 0; i <= n; i++) {
      double u = u0 + (u1 - u0) * i / n;
      for (int j = 0; j < n; j++) {
        double vA = v0 + (v1 - v0) * j / n;
        double vB = v0 + (v1 - v0) * (j + 1) / n;
        double[] a = P.p(u, vA), b = P.p(u, vB);
        segs.add(new Seg(a[0], a[1], a[2], b[0], b[1], b[2], c, 1f));
      }
    }
    for (int j = 0; j <= n; j++) {
      double v = v0 + (v1 - v0) * j / n;
      for (int i = 0; i < n; i++) {
        double uA = u0 + (u1 - u0) * i / n;
        double uB = u0 + (u1 - u0) * (i + 1) / n;
        double[] a = P.p(uA, v), b = P.p(uB, v);
        segs.add(new Seg(a[0], a[1], a[2], b[0], b[1], b[2], c, 1f));
      }
    }
  }

  // каркас сферы радиуса r
  static void addSphere(List<Seg> segs, double r, Color c, float w, int nth, int nph) {
    for (int i = 1; i < nth; i++) {
      double th = Math.PI * i / nth;
      for (int j = 0; j < nph; j++) {
        double ph1 = 2 * Math.PI * j / nph;
        double ph2 = 2 * Math.PI * (j + 1) / nph;
        double[] a = {r * Math.sin(th) * Math.cos(ph1), r * Math.sin(th) * Math.sin(ph1), r * Math.cos(th)};
        double[] b = {r * Math.sin(th) * Math.cos(ph2), r * Math.sin(th) * Math.sin(ph2), r * Math.cos(th)};
        segs.add(new Seg(a[0], a[1], a[2], b[0], b[1], b[2], c, w));
      }
    }
    for (int j = 0; j < nph; j += 2) {
      double ph = 2 * Math.PI * j / nph;
      for (int i = 0; i < nth; i++) {
        double th1 = Math.PI * i / nth;
        double th2 = Math.PI * (i + 1) / nth;
        double[] a = {r * Math.sin(th1) * Math.cos(ph), r * Math.sin(th1) * Math.sin(ph), r * Math.cos(th1)};
        double[] b = {r * Math.sin(th2) * Math.cos(ph), r * Math.sin(th2) * Math.sin(ph), r * Math.cos(th2)};
        segs.add(new Seg(a[0], a[1], a[2], b[0], b[1], b[2], c, w));
      }
    }
  }

  //  3D-график
  static void paint3D(Graphics2D g, int W, int H) {
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, W, H);

    double scale = Math.min(W, H) * 0.085;
    double cx = W * 0.5;
    double cy = H * 0.58;

    List<Seg> segs = new ArrayList<>();

    // плоскости-ограничения
    addPlane(segs, (u, v) -> new double[]{u, v, 3 - u - v}, -0.5, 3.5, -0.5, 3.5, 5, new Color(139, 169, 213));
    addPlane(segs, (u, v) -> new double[]{u + 1, u, v}, -1.0, 3.0, -0.5, 3.5, 5, new Color(228, 169, 109));

    // допустимая прямая
    double t0 = -1.0, t1 = 2.5;
    double[] pA = {t0 + 1, t0, 2 - 2 * t0};
    double[] pB = {t1 + 1, t1, 2 - 2 * t1};
    segs.add(new Seg(pA[0], pA[1], pA[2], pB[0], pB[1], pB[2], Color.BLACK, 3.5f));

    // сферы уровня
    addSphere(segs, Math.sqrt(3.5), new Color(236, 162, 162), 1.8f, 10, 20);
    addSphere(segs, Math.sqrt(5.0), new Color(160, 160, 160), 1.0f, 8, 16);

    segs.sort(Comparator.comparingDouble(s -> -s.depth()));

    for (Seg s : segs) {
      double[] a = toScreen(s.x1, s.y1, s.z1, scale, cx, cy);
      double[] b = toScreen(s.x2, s.y2, s.z2, scale, cx, cy);
      g.setColor(s.c);
      g.setStroke(new BasicStroke(s.w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
      g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
    }

    // оси
    drawAxis(g, 0, 0, 0, 3.5, 0, 0, new Color(93, 0, 180), "x", scale, cx, cy);
    drawAxis(g, 0, 0, 0, 0, 3.5, 0, new Color(0, 150, 0), "y", scale, cx, cy);
    drawAxis(g, 0, 0, 0, 0, 0, 3.5, new Color(0, 0, 180), "z", scale, cx, cy);

    // начало координат
    double[] o = toScreen(0, 0, 0, scale, cx, cy);
    g.setColor(Color.BLACK);
    g.fillOval((int) o[0] - 3, (int) o[1] - 3, 6, 6);

    // точка минимума
    double[] pm = toScreen(MIN_PT[0], MIN_PT[1], MIN_PT[2], scale, cx, cy);
    g.setColor(new Color(200, 0, 0));
    g.fillOval((int) pm[0] - 7, (int) pm[1] - 7, 14, 14);
    g.setStroke(new BasicStroke(2f));
    g.drawOval((int) pm[0] - 7, (int) pm[1] - 7, 14, 14);

    // радиус-вектор из начала в минимум
    g.setColor(new Color(200, 0, 0));
    g.setStroke(new BasicStroke(2f));
    g.draw(new Line2D.Double(o[0], o[1], pm[0], pm[1]));

    // векторы в точке минимума
    drawVec(g, MIN_PT, new double[]{3, 1, 2}, new Color(200, 0, 0), 0.35, "∇f", scale, cx, cy);
    drawVec(g, MIN_PT, new double[]{1, 1, 1}, new Color(60, 120, 220), 0.35, "∇h1", scale, cx, cy);
    drawVec(g, MIN_PT, new double[]{1, -1, 0}, new Color(230, 150, 70), 0.35, "∇h2", scale, cx, cy);

    // легенда
    drawLegend3D(g, W, H);
  }

  static void drawAxis(Graphics2D g, double x0, double y0, double z0, double x1, double y1, double z1, Color c, String name, double scale, double cx, double cy) {
    double[] a = toScreen(x0, y0, z0, scale, cx, cy);
    double[] b = toScreen(x1, y1, z1, scale, cx, cy);
    g.setColor(c);
    g.setStroke(new BasicStroke(1.5f));
    g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
    g.drawString(name, (int) b[0] + 4, (int) b[1] - 4);
  }

  static void drawVec(Graphics2D g, double[] base, double[] v, Color c, double k, String name, double scale, double cx, double cy) {
    double[] a = toScreen(base[0], base[1], base[2], scale, cx, cy);
    double[] b = toScreen(base[0] + k * v[0], base[1] + k * v[1], base[2] + k * v[2], scale, cx, cy);
    g.setColor(c);
    g.setStroke(new BasicStroke(2f));
    g.draw(new Line2D.Double(a[0], a[1], b[0], b[1]));
    double ang = Math.atan2(b[1] - a[1], b[0] - a[0]);
    int ah = 9;
    g.draw(new Line2D.Double(b[0], b[1], b[0] - ah * Math.cos(ang - 0.4), b[1] - ah * Math.sin(ang - 0.4)));
    g.draw(new Line2D.Double(b[0], b[1], b[0] - ah * Math.cos(ang + 0.4), b[1] - ah * Math.sin(ang + 0.4)));
    g.drawString(name, (int) b[0] + 6, (int) b[1] - 4);
  }

  static void drawLegend3D(Graphics2D g, int W, int H) {
    int x = 16, y = 16, w = 360, h = 220;
    g.setColor(new Color(255, 255, 255, 230));
    g.fillRect(x, y, w, h);
    g.setColor(Color.DARK_GRAY);
    g.drawRect(x, y, w, h);

    int lx = x + 12, ly = y + 22;
    g.setFont(new Font("SansSerif", Font.BOLD, 13));
    g.setColor(Color.BLACK);
    g.drawString("Метод множителей Лагранжа", lx, ly);
    ly += 22;
    g.setFont(new Font("SansSerif", Font.PLAIN, 12));

    ly = legendLine(g, lx, ly, new Color(139, 169, 213), "h1: x + y + z = 3 (плоскость)");
    ly = legendLine(g, lx, ly, new Color(228, 169, 109), "h2: x − y = 1 (плоскость)");
    ly = legendLine(g, lx, ly, Color.BLACK, "допустимая прямая = h1 ∩ h2");
    ly = legendLine(g, lx, ly, new Color(236, 162, 162), "сфера уровня f = 3.5 (касание)");
    ly = legendLine(g, lx, ly, new Color(160, 160, 160), "сфера уровня f = 5");
    ly = legendLine(g, lx, ly, new Color(200, 0, 0), "минимум (1.5, 0.5, 1), f = 3.5");
    ly = legendLine(g, lx, ly, new Color(60, 120, 220), "∇h1, ∇h2 — нормали ограничений");
    ly = legendLine(g, lx, ly, new Color(200, 0, 0), "∇f — градиент цели");

    g.setColor(Color.BLACK);
    g.setFont(new Font("SansSerif", Font.PLAIN, 12));
    g.drawString("∇f + λ1∇h1 + λ2∇h2 = 0,  λ1 = −2, λ2 = −1", lx, y + h - 10);
  }

  static int legendLine(Graphics2D g, int x, int y, Color c, String text) {
    g.setColor(c);
    g.setStroke(new BasicStroke(3f));
    g.draw(new Line2D.Double(x, y - 4, x + 26, y - 4));
    g.setColor(Color.BLACK);
    g.setStroke(new BasicStroke(1f));
    g.drawString(text, x + 34, y);
    return y + 20;
  }


  //  2D-график f(t) вдоль прямой
  static void paint2D(Graphics2D g, int W, int H) {
    g.setColor(Color.WHITE);
    g.fillRect(0, 0, W, H);

    int L = 70, R = W - 40, T = 50, B = H - 60;
    double tmin = -1.0, tmax = 2.0, fmin = 0.0, fmax = 10.0;

    // сетка
    g.setColor(new Color(230, 230, 230));
    g.setStroke(new BasicStroke(1f));
    for (double t = -1; t <= 2.001; t += 0.5)
      g.drawLine(map(t, tmin, tmax, L, R), T, map(t, tmin, tmax, L, R), B);
    for (double fv = 0; fv <= 10.001; fv += 1)
      g.drawLine(L, map(fv, fmin, fmax, B, T), R, map(fv, fmin, fmax, B, T));

    // оси
    g.setColor(Color.BLACK);
    g.setStroke(new BasicStroke(1.5f));
    g.drawLine(L, B, R, B);
    g.drawLine(L, B, L, T);
    g.setFont(new Font("SansSerif", Font.PLAIN, 12));
    g.drawString("t", R - 10, B + 20);
    g.drawString("f(t)", L - 40, T + 10);

    // засечки
    for (double t = -1; t <= 2.001; t += 0.5) {
      int x = map(t, tmin, tmax, L, R);
      g.drawLine(x, B, x, B + 5);
      g.drawString(String.format("%.1f", t), x - 10, B + 20);
    }
    for (double fv = 0; fv <= 10.001; fv += 2) {
      int y = map(fv, fmin, fmax, B, T);
      g.drawLine(L - 5, y, L, y);
      g.drawString(String.format("%.0f", fv), L - 25, y + 4);
    }

    // парабола f(t) = 6t² - 6t + 5
    g.setColor(new Color(30, 100, 220));
    g.setStroke(new BasicStroke(2.5f));
    Path2D path = new Path2D.Double();
    for (int k = 0; k <= 400; k++) {
      double t = tmin + (tmax - tmin) * k / 400.0;
      double fv = 6 * t * t - 6 * t + 5;
      double x = map(t, tmin, tmax, L, R);
      double y = map(fv, fmin, fmax, B, T);
      if (k == 0) path.moveTo(x, y); else path.lineTo(x, y);
    }
    g.draw(path);

    // минимум
    double tStar = 0.5, fStar = 3.5;
    double xs = map(tStar, tmin, tmax, L, R);
    double ys = map(fStar, fmin, fmax, B, T);
    g.setColor(new Color(220, 0, 0));
    g.fillOval((int) xs - 7, (int) ys - 7, 14, 14);
    g.setStroke(new BasicStroke(2f));
    g.drawOval((int) xs - 7, (int) ys - 7, 14, 14);

    g.setColor(Color.BLACK);
    g.setFont(new Font("SansSerif", Font.PLAIN, 13));
    g.drawString("t* = 0.5,  f = 3.5  →  (x, y, z) = (1.5, 0.5, 1)", (int) xs + 12, (int) ys - 10);

    // легенда
    int lx = L + 20, ly = T + 30;
    g.setColor(new Color(255, 255, 255, 230));
    g.fillRect(lx - 8, ly - 18, 340, 80);
    g.setColor(Color.DARK_GRAY);
    g.drawRect(lx - 8, ly - 18, 340, 80);
    g.setColor(Color.BLACK);
    g.setFont(new Font("SansSerif", Font.BOLD, 12));
    g.drawString("f(t) = 6t² − 6t + 5,   t = y", lx, ly);
    g.setFont(new Font("SansSerif", Font.PLAIN, 12));
    g.setColor(new Color(30, 100, 220));
    g.setStroke(new BasicStroke(2.5f));
    g.draw(new Line2D.Double(lx, ly + 14, lx + 26, ly + 14));
    g.setColor(Color.BLACK);
    g.drawString("целевая функция вдоль прямой", lx + 34, ly + 18);
    g.setColor(new Color(220, 0, 0));
    g.fillOval(lx + 8, ly + 30, 10, 10);
    g.setColor(Color.BLACK);
    g.drawString("точка условного минимума", lx + 34, ly + 40);

    // заголовок
    g.setFont(new Font("SansSerif", Font.BOLD, 14));
    g.drawString("f(t) вдоль допустимой прямой: x = t+1, y = t, z = 2 − 2t", L, T - 20);
  }

  static int map(double v, double vmin, double vmax, int a, int b) {
    return (int) Math.round(a + (v - vmin) / (vmax - vmin) * (b - a));
  }
}