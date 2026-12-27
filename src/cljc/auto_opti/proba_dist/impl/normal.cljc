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

(defn- cumulative
  [mu sd x]
  (* 0.5 (+ 1 (opt-maths-gamma/erf (/ (- x mu) (opt-maths/sqrt (* 2 sd sd)))))))

(defrecord Normal [prng mu sd]
  opt-dstb-prot/Distribution
    (draw [_] (+ (* (rand-normal prng) sd) mu))
    (median [_] mu)
    (cumulative [_ p] (cumulative mu sd p))
    (minimum [_] opt-maths/negative-infinity)
    (maximum [_] opt-maths/infinity)
    (quantile [_ p] (quantile mu sd p)))

(defn make
  "Generates a normal distribution based on `prng` with mean `mu` and standard deviation `sd`, `{:mu ∈ ℝ, :sd ∈ ℝ > 0}`."
  [prng mu sd]
  (when (and (number? mu) (number? sd) (pos? sd)) (->Normal prng mu sd)))

(defn- cumulative-integer
  "The integer part goes towards 0: `k` is drawn for the real numbers of `[k;k+1[` when positive, of `]k-1;k]` when
  negative, of `]-1;1[` for `0`."
  [mu sd x]
  (let [k (opt-maths/floor x)] (cumulative mu sd (if (neg? k) k (inc k)))))

(defn- quantile-integer
  [mu sd p]
  (cond
    (<= p 0) opt-maths/negative-infinity
    (>= p 1) opt-maths/infinity
    :else
    (let [x (opt-maths/ceil (quantile mu sd p))]
      (opt-dstb-prot/first-reaching #(cumulative-integer mu sd %) p (if (pos? x) (dec x) x)))))

(defrecord NormalInteger [prng mu sd]
  opt-dstb-prot/Distribution
    (draw [_] (int (+ (* (rand-normal prng) sd) mu)))
    (median [_] (quantile-integer mu sd 0.5))
    (cumulative [_ p] (cumulative-integer mu sd p))
    (minimum [_] opt-maths/negative-infinity)
    (maximum [_] opt-maths/infinity)
    (quantile [_ p] (quantile-integer mu sd p)))

(defn make-integer
  "Generates a normal distribution of integers, `{:mu ∈ ℝ, :sd ∈ ℝ > 0}`."
  [prng mu sd]
  (when (and (number? mu) (number? sd) (pos? sd)) (->NormalInteger prng mu sd)))
