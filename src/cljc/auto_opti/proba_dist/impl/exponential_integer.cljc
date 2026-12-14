(ns auto-opti.proba-dist.impl.exponential-integer
  "Exponential distribution based on [inversion method](https://en.wikipedia.org/wiki/Inverse_transform_sampling).

  See the [wiki article](https://en.wikipedia.org/wiki/Exponential_distribution)."
  {:no-doc true}
  (:require
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-dstb-prot]))

(defrecord ExponentialInteger [prng rate]
  opt-dstb-prot/Distribution
    (draw [_]
      (let [u (opt-prng-stateful/rnd-double prng 0.0 1.0)]
        ;; u is in [0 ; 1[, 1.0 replaces 0.0 so log is never -infinity
        (int (/ (- (opt-maths/log (if (zero? u) 1.0 u))) rate))))
    (median [_] (int (/ (- (opt-maths/log 0.5)) rate)))
    (cumulative [_ p] (- 1.0 (opt-maths/exp (- (* rate p)))))
    (minimum [_] 0)
    (maximum [_] opt-maths/infinity)
    (quantile [_ x] (/ (- (opt-maths/log (- 1.0 x))) rate)))

(defn make
  "Generates an integer exponential distribution based on `prng` with rate `rate`, `{:rate ∈ ℝ > 0}`."
  [prng rate]
  (when (and (number? rate) (pos? rate)) (->ExponentialInteger prng rate)))
