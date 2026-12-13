"""
Гибридный метод оптимизации: ACO на сетке + последовательное сгущение сетки, вариант № 10
Автор: Толстухина Ксения Александровна, K3339

Обязательный интерфейс (не менять):
    optimize(f, bounds, max_nfe=10_000, seed=None, constraints=None, **params) -> dict

Возвращаемый словарь:
    x — np.ndarray shape (2,) — найденная точка
    f — float — значение f(x)
    nfe — int — число вычислений f
    history — list[float] — лучшее значение после каждого вычисления f
    switches — list[(int, str)] — моменты переключения (сгущения сетки)
    snapshots — list[(int, str, np.ndarray)] — положения «муравьёв» (n, 2)

Идея: непрерывную задачу превращаем в комбинаторную. Область накрываем сеткой узлов.
Муравей строит путь из двух шагов: выбирает узел по x1, затем, с учётом выбранного x1,
узел по x2. Феромон лежит на «рёбрах» графа. Когда феромон сошёлся (или прогресса нет),
сетка сгущается вокруг лучшей точки, феромон сбрасывается, и всё повторяется на меньшем масштабе.

Правила:
  * все компоненты — собственная реализация, только numpy;
  * functions.py не импортируется, известный минимум не используется;
  * внутри optimize нет печати и рисования;
  * все случайные числа — из rng = np.random.default_rng(seed);
  * все вычисления f идут через Budget.eval, max_nfe не превышается.
"""
from __future__ import annotations

import numpy as np

# ------------------------------------------------------------- параметры метода
DEFAULTS = dict(
    n_nodes=21,          # узлов сетки по каждой координате (нечетное: центр окна узел)
    n_ants=12,           # муравьев в одной итерации
    alpha=1.0,           # степень влияния феромона в вероятности выбора узла
    rho=0.15,            # коэффициент испарения феромона
    n_elite=3,           # сколько лучших муравьев итерации откладывают феромон
    tau_min=0.02,        # нижняя граница феромона (чтобы вероятность узла не стала нулем)
    tau_max=20.0,        # верхняя граница феромона
    zoom=1.5,            # половина нового окна = zoom * шаг старой сетки
    patience=10,         # итераций без улучшения -> сгущаем сетку
    conc_thr=0.9,        # доля вероятности на лучшем узле -> сгущаем сетку
    min_width=1e-7,      # окно уже этой доли области -> точность исчерпана, перезапуск с полной области
    refine=True,         # включить сгущение сетки (False — компонент «только ACO»)
    use_pheromone=True,  # включить феромон (False — компонент «только сгущение сетки»)
)


class Budget:
    def __init__(self, f, bounds, max_nfe, constraints=None, penalty=1e6):
        self.f, self.max_nfe = f, max_nfe
        self.lo = np.array([b[0] for b in bounds], dtype=float)
        self.hi = np.array([b[1] for b in bounds], dtype=float)
        self.constraints = list(constraints or [])
        self.penalty = penalty
        self.nfe = 0
        self.best_x, self.best_f = None, np.inf
        self.history, self.switches, self.snapshots = [], [], []

    @property
    def left(self) -> int:
        return self.max_nfe - self.nfe

    def clip(self, x):
        return np.clip(x, self.lo, self.hi)

    def violation(self, x):
        return sum(max(0.0, g(x)) for g in self.constraints)

    def eval(self, x) -> float:
        """Значение со штрафом за нарушение ограничений; inf, если бюджет исчерпан."""
        if self.nfe >= self.max_nfe:
            return np.inf
        x = self.clip(np.asarray(x, dtype=float))
        self.nfe += 1
        fx = float(self.f(x))
        v = self.violation(x)
        val = fx + self.penalty * v
        if v == 0 and fx < self.best_f:
            self.best_f, self.best_x = fx, x.copy()
        self.history.append(self.best_f)
        return val

    def stage(self, name):
        self.switches.append((self.nfe, name))

    def snap(self, name, points):
        self.snapshots.append((self.nfe, name, np.array(points, dtype=float).copy()))

    def result(self):
        x = self.best_x if self.best_x is not None else (self.lo + self.hi) / 2
        return {"x": x, "f": self.best_f, "nfe": self.nfe, "history": self.history,
                "switches": self.switches, "snapshots": self.snapshots}


# ------------------------------------------------------------- компоненты гибрида
def _make_window(center, half, lo, hi):
    """Окно [c-half, c+half] по каждой координате; если вылезает за область, то сдвигаем
    внутрь (ширина сохраняется), а если окно шире области, то обрезаем до области"""
    a = center - half
    b = center + half
    shift = np.where(a < lo, lo - a, 0.0) + np.where(b > hi, hi - b, 0.0)
    a, b = a + shift, b + shift
    return np.maximum(a, lo), np.minimum(b, hi)


def _choose(rng, weights):
    """Выбор индекса пропорционально весам"""
    w = weights / weights.sum()
    return int(rng.choice(len(w), p=w))


def aco_grid_stage(B: Budget, rng, a, b, p, name, last):
    """Одна стадия: ACO на сетке n x n в прямоугольнике [a, b]

    Граф: старт -> узел по x1 (феромон tau1[i]) -> узел по x2 (феромон tau2[i, j])
    Возвращает (индекс лучшего узла, число итераций)
    """
    n = p["n_nodes"]
    g1 = np.linspace(a[0], b[0], n)
    g2 = np.linspace(a[1], b[1], n)
    tau1 = np.ones(n)
    tau2 = np.ones((n, n))
    cache = {}
    stage_best_f, stage_best = np.inf, (n // 2, n // 2)
    stale = 0  # итераций подряд без улучшения лучшего узла стадии
    idle = 0  # итераций подряд, где не было ни одного нового вычисления
    B.stage(name)
    B.snap(f"{name}: старт", np.array([[g1[n // 2], g2[n // 2]]]))

    while B.left > 0:
        # муравьи строят пути
        ants = []
        for _ in range(p["n_ants"]):
            if p["use_pheromone"]:
                i = _choose(rng, tau1 ** p["alpha"])
                j = _choose(rng, tau2[i] ** p["alpha"])
            else:  # без феромона: равномерный случайный выбор
                i, j = int(rng.integers(n)), int(rng.integers(n))
            ants.append((i, j))

        # оценка путей (только новые узлы стоят вычислений)
        new_evals = 0
        scored = []
        for (i, j) in ants:
            if (i, j) not in cache:
                if B.left <= 0:
                    continue
                cache[(i, j)] = B.eval(np.array([g1[i], g2[j]]))
                new_evals += 1
            scored.append((cache[(i, j)], i, j))
        if not scored:
            break
        scored.sort()
        improved = scored[0][0] < stage_best_f - 1e-15
        if improved:
            stage_best_f, stage_best = scored[0][0], (scored[0][1], scored[0][2])
            stale = 0
        else:
            stale += 1
        idle = 0 if new_evals else idle + 1

        # обновление феромона: испарение + вклад лучших муравьев
        if p["use_pheromone"]:
            tau1 *= (1.0 - p["rho"])
            tau2 *= (1.0 - p["rho"])
            k = p["n_elite"]
            for r, (_, i, j) in enumerate(scored[:k]):
                d = (k - r) / k  # вес по рангу: лучший — 1, остальные меньше
                tau1[i] += d
                tau2[i, j] += d
            bi, bj = stage_best  # элитный муравей: лучший узел стадии
            tau1[bi] += 1.0
            tau2[bi, bj] += 1.0
            np.clip(tau1, p["tau_min"], p["tau_max"], out=tau1)
            np.clip(tau2, p["tau_min"], p["tau_max"], out=tau2)

        # критерии завершения стадии
        if not last:
            conc = 0.0
            if p["use_pheromone"]:
                pi = tau1 / tau1.sum()
                pj = tau2[stage_best[0]] / tau2[stage_best[0]].sum()
                conc = min(pi[stage_best[0]], pj[stage_best[1]])
            if stale >= p["patience"] or conc >= p["conc_thr"] or idle >= 3:
                break
        elif idle >= 50:  # финальная сетка исчерпана
            break

    B.snap(f"{name}: конец", np.array([[g1[i], g2[j]] for (i, j) in cache]))
    return stage_best, g1, g2


def optimize(f, bounds, max_nfe=10_000, seed=None, constraints=None, **params):
    p = {**DEFAULTS, **params}
    rng = np.random.default_rng(seed)
    B = Budget(f, bounds, max_nfe, constraints)

    a, b = B.lo.copy(), B.hi.copy()
    stage_no, cycle = 1, 1
    while B.left > 0:
        last = not p["refine"]
        tag = f"цикл {cycle}, сетка {stage_no}"
        aco_grid_stage(B, rng, a, b, p, tag, last)
        if not p["refine"] or B.best_x is None:
            break
        # сгущение сетки вокруг лучшей найденной точки
        step = (b - a) / (p["n_nodes"] - 1)
        a, b = _make_window(B.best_x, p["zoom"] * step, B.lo, B.hi)
        stage_no += 1
        if np.all(b - a < p["min_width"] * (B.hi - B.lo)):
            # точность по сетке исчерпана: начинаем новый цикл с полной области
            # лучшая точка B.best_x при этом сохраняется
            a, b = B.lo.copy(), B.hi.copy()
            stage_no, cycle = 1, cycle + 1
    return B.result()
