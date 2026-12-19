(ns auto-opti.problems.montecarlo
  "Estimation of `π` by the Monte-Carlo method (#101): a dart, a point drawn uniformly in the square `[-r, r[²`, falls
  in the disk of radius `r` centered on the origin with probability `π/4`, the ratio of their surfaces; so `4·k/n`,
  `k` darts in the disk out of `n`, estimates `π`.

  * [[dart]], the dart of a seed: one generator per dart, so a dart is the same whatever the darts drawn before it
    (seeds by address: the child `i` of a seed gives the dart `i`, see `auto-opti.seed/child`);
  * [[draw-dart]], the next dart of a generator, for a sequence of darts drawn with one generator;
  * [[draw-in?]], the same draw, only telling whether the dart is in the disk, to count the darts without building them;
  * [[estimate]], the estimation of `π` from the counts alone, with its confidence interval.

  A dart is a map: `::x`, `::y`, `::distance` to the origin, and `::in?`, true when that distance is less than `r`.
  The generator is `:xoroshiro128`, portable: the same seed gives the same darts on the JVM and in JavaScript."
  (:require
   [auto-opti.maths                  :as opt-maths]
   [auto-opti.prng.impl.xoroshiro128 :as opt-prng-xoro]
   [auto-opti.prng.stateful          :as opt-prng-stateful]
   [auto-opti.sample                 :as opt-sample]))

(defn- distance
  "The distance of the point `x`, `y` to the origin."
  ^double [^double x ^double y]
  (opt-maths/sqrt (+ (* x x) (* y y))))

(defn draw-dart
  "The next dart drawn with `prng`, uniformly in the square `[-radius, radius[²`: `x`, then `y`.

  `-radius` is given by the caller, which computes it once for all its darts."
  [prng ^double -radius ^double radius]
  (let [x (opt-prng-stateful/rnd-double prng -radius radius)
        y (opt-prng-stateful/rnd-double prng -radius radius)
        d (distance x y)]
    {::x x
     ::y y
     ::distance d
     ::in? (< d radius)}))

(defn draw-in?
  "Is the next dart drawn with `prng` in the disk? The `::in?` of [[draw-dart]], from the same two draws, without
  building the dart."
  [prng ^double -radius ^double radius]
  (< (distance (opt-prng-stateful/rnd-double prng -radius radius)
               (opt-prng-stateful/rnd-double prng -radius radius))
     radius))

(defn dart
  "The dart of `seed`, a uuid: drawn uniformly in the square `[-radius, radius[²` with a generator of its own."
  [seed ^double radius]
  (draw-dart (opt-prng-xoro/make seed) (- radius) radius))

(defn estimate
  "The estimation of `π` after `n` darts, `k` of them in the disk: the mean of `4` for a dart in the disk and `0`
  outside, with its confidence interval at the critical value `z`, e.g. `auto-opti.sample/z-95` (none for a single
  dart), in constant time (see `auto-opti.sample/proportion`)."
  [k n z]
  (opt-sample/proportion k n 4 z))
