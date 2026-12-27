(ns auto-opti.proba-dist.impl.uniform-integer
  "An uniform distribution of integers."
  {:no-doc true}
  (:require
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]))

(defn- cumulative
  [a b x]
  (cond
    (< x a) 0.0
    (>= x (dec b)) 1.0
    :else (/ (+ 1.0 (- (opt-maths/floor x) a)) (- b a))))

(defn- quantile
  [a b p]
  (cond
    (<= p 0) a
    (>= p 1) (dec b)
    :else (opt-distribution-prot/first-reaching #(cumulative a b %)
                                                p
                                                (+ a (dec (opt-maths/ceil (* p (- b a))))))))

(defrecord UniformInteger [prng a b]
  opt-distribution-prot/Distribution
    (draw [_] (opt-prng-stateful/rnd-int prng a b))
    (median [_] (quantile a b 0.5))
    (cumulative [_ p] (cumulative a b p))
    (minimum [_] (reduce opt-maths/min [a b]))
    (maximum [_] (dec (reduce opt-maths/max [a b])))
    (quantile [_ p] (quantile a b p)))

(defn make
  "Generates a uniform distribution of the integers of `[a;b[`, `{:a ∈ ℤ, :b ∈ ℤ > a}`."
  [prng a b]
  (when (and (int? a) (int? b) (< a b)) (->UniformInteger prng a b)))
