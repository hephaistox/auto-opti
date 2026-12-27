(ns auto-opti.proba-dist.impl.exponential-integer
  "Exponential distribution based on [inversion method](https://en.wikipedia.org/wiki/Inverse_transform_sampling).

  See the [wiki article](https://en.wikipedia.org/wiki/Exponential_distribution)."
  {:no-doc true}
  (:require
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-dstb-prot]))

(defn- cumulative
  "An integer `k` is drawn for the real numbers of `[k;k+1[`."
  [rate x]
  (if (neg? x) 0.0 (- 1.0 (opt-maths/exp (- (* rate (inc (opt-maths/floor x))))))))

(defn- quantile
  [rate p]
  (cond
    (<= p 0) 0
    (>= p 1) opt-maths/infinity
    :else (opt-dstb-prot/first-reaching
           #(cumulative rate %)
           p
           (max 0 (dec (opt-maths/ceil (/ (- (opt-maths/log (- 1.0 p))) rate)))))))

(defrecord ExponentialInteger [prng rate]
  opt-dstb-prot/Distribution
    (draw [_]
      (let [u (opt-prng-stateful/rnd-double prng 0.0 1.0)]
        ;; u is in [0 ; 1[, 1.0 replaces 0.0 so log is never -infinity
        (int (/ (- (opt-maths/log (if (zero? u) 1.0 u))) rate))))
    (median [_] (quantile rate 0.5))
    (cumulative [_ p] (cumulative rate p))
    (minimum [_] 0)
    (maximum [_] opt-maths/infinity)
    (quantile [_ x] (quantile rate x)))

(defn make
  "Generates an integer exponential distribution based on `prng` with rate `rate`, `{:rate ∈ ℝ > 0}`."
  [prng rate]
  (when (and (number? rate) (pos? rate)) (->ExponentialInteger prng rate)))
