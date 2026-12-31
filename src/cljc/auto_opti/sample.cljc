(ns auto-opti.sample
  "Functions manipulating set of numbers for probalistic analyzis.

  Some functions are inspired from `https://github.com/MastodonC/kixi.stats`.
  and optimization tips about `http://hugoduncan.org/criterium/0.4/uberdoc.html`."
  (:require
   [auto-opti.maths       :as opt-maths]
   [auto-opti.maths.gamma :as opt-maths-gamma]
   [auto-opti.proba-dist  :as opt-dstb]))

(defn average
  "Compute the average of the collection `coll`.

  Execution time mean : 86.310310 µs, std-dev 546.868164 ns."
  [coll]
  (let [n (count coll)] (when (pos? n) (/ (reduce + 0 coll) n))))

(defn variance
  "Variance of a collection `coll`.

  Execution time mean : 76.108405 µs, std-dev = 1.321352 ns"
  [coll]
  (let [[sum-of-squares sum-of n]
        (reduce (fn [[^double sum-of-squares ^double sum-of k] ^double elt]
                  [(+ sum-of-squares (opt-maths/square elt)) (+ sum-of elt) (inc k)])
                [0 0 0]
                coll)]
    (when-not (or (nil? n) (zero? n)) (- (/ sum-of-squares n) (opt-maths/square (/ sum-of n))))))

(defn standard-deviation
  "Returns the standard deviation of the collection `coll`."
  [coll]
  (when-let [v (variance coll)] (when (some? v) (opt-maths/sqrt v))))

(defn median
  "Returns the median of the collection `coll`."
  [coll]
  (let [sorted (sort coll)
        n (count sorted)
        i (bit-shift-right n 1)]
    (when (pos? n) (if (odd? n) (nth sorted i) (average [(nth sorted (dec i)) (nth sorted i)])))))

(defn quantile
  "Returns the quantile `q`, between `0` and `1`, of the collection `coll`: the value below which the share `q` of its
  elements lies, `0.9` for the 90% quantile. Between two elements, the value is interpolated, so that `0.5` is the
  [[median]], `0` the minimum and `1` the maximum. `nil` for an empty collection."
  [coll q]
  (let [sorted (vec (sort coll))
        last-rank (dec (count sorted))]
    (when-not (neg? last-rank)
      (let [rank (* (double q) last-rank)
            i (int rank)
            low (nth sorted i)]
        (if (= i last-rank) (double low) (+ low (* (- rank i) (- (nth sorted (inc i)) low))))))))

(defn midrange
  "Find the midrange of the collection `coll`."
  [coll]
  (when-not (empty? coll)
    (average [(reduce opt-maths/min-double coll) (reduce opt-maths/max-double coll)])))

(defn n "Returns the number of elements in the sample" [coll] (count coll))

(defn erf
  "Error function of `x`, the one of `auto-opti.maths.gamma/erf` (Chebyshev approximation), with an error far below
  `1.5e-7`."
  [x]
  (opt-maths-gamma/erf x))

(defn freq
  "Compute frequencies of element based on their interval"
  [coll interval]
  (->> coll
       (map #(* interval (int (/ % interval))))
       frequencies))

;; ********************************************************************************
;; Estimation of a mean and its confidence interval (US-054, #98)
;; ********************************************************************************

(defn critical-value
  "The critical value of the standard normal law at risk `alpha`, two-tailed: the quantile `1 - alpha/2`, `1.96` at
  `0.05`. A formula: no distribution nor generator is built (#99)."
  [alpha]
  (opt-dstb/normal-critical-value alpha))

(def z-95
  "The critical value of a 95% confidence interval, two-tailed, under the normal approximation: `1.96`."
  (critical-value 0.05))

(defn add-value
  "The running aggregate `agg` (`{}` at first) updated with the value `x`, by Welford's algorithm: one pass, numerically
  stable. Returns the number `:n` of values, their `:mean`, `:m2` (sum of squared deviations to the mean), the sample
  standard deviation `:std-dev` (divided by `n - 1`, `0.0` for a single value), and the half width `:ci-half-width`
  and bounds `:ci` of the confidence interval of the mean, `nil` for a single value.

  `z` is the critical value of the interval, [[z-95]] by default."
  ([agg x] (add-value agg x z-95))
  ([{:keys [n mean m2]
     :or {n 0
          mean 0.0
          m2 0.0}}
    x
    z]
   (let [n (inc n)
         delta (- x mean)
         mean (+ mean (/ delta n))
         m2 (+ m2 (* delta (- x mean)))
         variance (if (> n 1) (/ m2 (dec n)) 0.0)
         std-dev (opt-maths/sqrt variance)
         half-width (when (> n 1) (/ (* z std-dev) (opt-maths/sqrt n)))]
     {:n n
      :mean mean
      :m2 m2
      :std-dev std-dev
      :ci-half-width half-width
      :ci (when half-width [(- mean half-width) (+ mean half-width)])})))

(defn convergence
  "The aggregates after each of the `values`, see [[add-value]], without `:m2`."
  ([values] (convergence values z-95))
  ([values z] (mapv #(dissoc % :m2) (rest (reductions #(add-value %1 %2 z) {} values)))))

(defn aggregate
  "The aggregate of `values`, see [[convergence]]; `nil` for no value."
  ([values] (aggregate values z-95))
  ([values z]
   (some-> (reduce #(add-value %1 %2 z) nil values)
           (dissoc :m2))))

(defn proportion
  "The estimation of the mean of a variable worth `scale` for a success and `0` for a failure, from the counts alone:
  `k` successes out of `n` trials, `n` > 0. In constant time, whatever `n`: `4` as `scale` estimates π from the darts
  in the circle.

  Returns the `:mean`, `scale × k / n`, and `:ci`, the bounds of the confidence interval of the mean (sample standard
  deviation, normal approximation), `nil` for a single trial. `z` is the critical value, [[z-95]] by default."
  ([k n scale] (proportion k n scale z-95))
  ([k n scale z]
   (let [scale (double scale)
         mean (/ (* scale k) n)
         half-width
         (when (> n 1)
           (let [variance (/ (+ (* k (- scale mean) (- scale mean)) (* (- n k) mean mean)) (dec n))]
             (/ (* z (opt-maths/sqrt variance)) (opt-maths/sqrt n))))]
     {:mean mean
      :ci (when half-width [(- mean half-width) (+ mean half-width)])})))
