(ns auto-opti.proba-dist.impl.normal
  "Normal distribution."
  {:no-doc true}
  (:require
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.maths.gamma                      :as opt-maths-gamma]
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-dstb-prot]))

(defn rand-normal
  [prng]
  (* (opt-maths/sqrt (* -2 (opt-maths/log (opt-prng-stateful/rnd-double prng 0 1))))
     (opt-maths/cos (* 2 opt-maths/PI (opt-prng-stateful/rnd-double prng 0 1)))))

(defn quantile
  "The quantile at `p` of the normal law of mean `mu` and standard deviation `sd`: a formula, with no generator."
  [mu sd p]
  (+ (* -1.41421356237309505 sd (opt-maths-gamma/erfcinv (* 2 p))) mu))

(defrecord Normal [prng mu sd]
  opt-dstb-prot/Distribution
    (draw [_] (+ (* (rand-normal prng) sd) mu))
    (median [_] mu)
    (cumulative [_ p] (* 0.5 (+ 1 (opt-maths-gamma/erf (/ (- p mu) (opt-maths/sqrt (* 2 sd sd)))))))
    (minimum [_] opt-maths/negative-infinity)
    (maximum [_] opt-maths/infinity)
    (quantile [_ p] (quantile mu sd p)))

(defn make
  "Generates a normal distribution based on `prng` with mean `mu` and standard deviation `sd`, `{:mu ∈ ℝ, :sd ∈ ℝ > 0}`."
  [prng mu sd]
  (when (and (number? mu) (number? sd) (pos? sd)) (->Normal prng mu sd)))

(defrecord NormalInteger [prng mu sd]
  opt-dstb-prot/Distribution
    (draw [_] (int (+ (* (rand-normal prng) sd) mu)))
    (median [_] mu)
    (cumulative [_ p] (* 0.5 (+ 1 (opt-maths-gamma/erf (/ (- p mu) (opt-maths/sqrt (* 2 sd sd)))))))
    (minimum [_] opt-maths/negative-infinity)
    (maximum [_] opt-maths/infinity)
    (quantile [_ p] (int (quantile mu sd p))))

(defn make-integer
  "Generates a normal distribution of integers, `{:mu ∈ ℝ, :sd ∈ ℝ > 0}`."
  [prng mu sd]
  (when (and (number? mu) (number? sd) (pos? sd)) (->NormalInteger prng mu sd)))
