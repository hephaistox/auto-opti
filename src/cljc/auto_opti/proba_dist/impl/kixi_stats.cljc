(ns auto-opti.proba-dist.impl.kixi-stats
  "Proxy for kixi-stats distributions.

  Each draw is seeded from `prng`, so kixi distributions are reproducible like the others.

  See the [github repo](https://github.com/MastodonC/kixi.stats)."
  {:no-doc true}
  (:require
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]
   [kixi.stats.distribution                    :as kixi-distribution]))

(def ^:private seed-bound
  "Upper bound (excluded) of the seed drawn from `prng` for each kixi draw: an int, identical in clj and cljs."
  2147483647)

(defrecord Kixi [kixi-object prng]
  opt-distribution-prot/Distribution
    (draw [_]
      (first (kixi-distribution/sample 1
                                       kixi-object
                                       {:seed (opt-prng-stateful/rnd-int prng 0 seed-bound)})))
    (median [_] (kixi-distribution/median kixi-object))
    (cumulative [_ p] (kixi-distribution/cdf kixi-object p))
    (minimum [_] (kixi-distribution/minimum kixi-object))
    (maximum [_] (kixi-distribution/maximum kixi-object))
    (quantile [_ x] (kixi-distribution/quantile kixi-object x)))

(defn make-bernoulli
  "Returns a Bernoulli distribution. `{:p ∈ [0 1]}`."
  [prng p]
  (when (and (number? p) (<= 0.0 p 1.0)) (->Kixi (kixi-distribution/bernoulli {:p p}) prng)))

(defn make-beta
  "Returns a beta distribution. `{:alpha ∈ ℝ > 0, :beta ∈ ℝ > 0}`."
  [prng alpha beta]
  (when (and (pos? alpha) (pos? beta))
    (->Kixi (kixi.stats.distribution/beta {:alpha alpha
                                           :beta beta})
            prng)))

(defn make-beta-binomial
  "Returns a beta distribution. `{:n ∈ ℕ > 0, :alpha ∈ ℝ > 0, :beta ∈ ℝ > 0}`."
  [prng n alpha beta]
  (when (and (pos-int? n) (number? alpha) (number? beta) (pos? alpha) (pos? beta))
    (->Kixi (kixi.stats.distribution/beta-binomial {:n n
                                                    :alpha alpha
                                                    :beta beta})
            prng)))

(defn make-binomial
  "Return a binomial distribution. `{:n ∈ ℕ, :p ∈ [0 1]}`."
  [prng n p]
  (when (and (nat-int? n) (number? p) (<= 0.0 p 1.0))
    (->Kixi (kixi-distribution/binomial {:n n
                                         :p p})
            prng)))

(defn make-cauchy
  "Returns a Cauchy distribution. `{:location ∈ ℝ, :scale ∈ ℝ > 0}`."
  [prng location scale]
  (when (and (number? location) (number? scale) (pos? scale))
    (->Kixi (kixi-distribution/cauchy {:location location
                                       :scale scale})
            prng)))

(defn make-chi-squared
  "Returns a chi-squared distribution. `{:k ∈ ℕ > 0}`."
  [prng k]
  (when (pos-int? k) (->Kixi (kixi-distribution/chi-squared {:k k}) prng)))

(defn make-dirichlet
  "Returns a Dirichlet distribution. `{:alphas [ℝ >= 0, ...]}`."
  [prng alphas]
  (when (every? #(and (number? %) (>= % 0)) alphas)
    (->Kixi (kixi-distribution/dirichlet {:alphas alphas}) prng)))

(defn make-dirichlet-multinomial
  "Returns a Dirichlet-multinomial distribution. `{:n ∈ ℕ, :alphas [ℝ >= 0, ...]}`."
  [prng n alphas]
  (when (and (nat-int? n) (every? #(and (number? %) (>= % 0)) alphas))
    (->Kixi (kixi-distribution/dirichlet-multinomial {:alphas alphas
                                                      :n n})
            prng)))

(defn make-f
  "Returns an F distribution. `{:d1 ∈ ℝ > 0, :d2 ∈ ℝ > 0}`."
  [prng d1 d2]
  (when (and (number? d1) (number? d2) (pos? d1) (pos? d2))
    (->Kixi (kixi-distribution/f {:d1 d1
                                  :d2 d2})
            prng)))

(defn make-gamma-rate
  "Returns a gamma distribution. `{:shape ∈ ℝ > 0, :rate ∈ ℝ > 0}`."
  [prng shape rate]
  (when (and (number? shape) (number? rate) (pos? shape) (pos? rate))
    (->Kixi (kixi-distribution/gamma {:shape shape
                                      :rate rate})
            prng)))

(defn make-gamma-scale
  "Returns a gamma distribution. `{:shape ∈ ℝ > 0, :scale ∈ ℝ > 0}`."
  [prng shape scale]
  (when (and (number? shape) (number? scale) (pos? shape) (pos? scale))
    (->Kixi (kixi-distribution/gamma {:shape shape
                                      :scale scale})
            prng)))

(defn make-log-normal
  "Returns a Log-normal distribution. The parameters are the log of the mean and sd of this distribution. `{:location ∈ ℝ, :scale ∈ ℝ > 0}`."
  [prng location scale]
  (when (and (number? location) (number? scale) (pos? scale))
    (->Kixi (kixi.stats.distribution/log-normal {:location location
                                                 :scale scale})
            prng)))

(defn make-multinomial
  "Returns a multinomial distribution. `{:n ∈ ℕ > 0, :probs [ℝ >= 0, ...]}` Probabilities should be >= 0 and sum to 1."
  [prng n probs]
  (when (and (pos-int? n) (every? #(and (number? %) (<= 0 % 1)) probs))
    (->Kixi (kixi.stats.distribution/multinomial {:n n
                                                  :probs probs})
            prng)))

(defn make-pareto
  "Returns a Pareto distribution. `{:scale ∈ ℝ > 0, :shape ∈ ℝ > 0}`."
  [prng scale shape]
  (when (and (number? scale) (number? shape) (pos? scale) (pos? shape))
    (->Kixi (kixi.stats.distribution/pareto {:shape shape
                                             :scale scale})
            prng)))

(defn make-poisson
  "Returns a Poisson distribution. `{:lambda ∈ ℝ > 0}`."
  [prng lambda]
  (when (and (number? lambda) (pos? lambda))
    (->Kixi (kixi.stats.distribution/poisson {:lambda lambda}) prng)))

(defn make-t
  "Returns a t distribution. `{:v ∈ ℝ > 0}`."
  [prng v]
  (when (and (number? v) (pos? v)) (->Kixi (kixi.stats.distribution/t {:v v}) prng)))

(defn make-weibull
  "Returns a weibull distribution. `{:shape ∈ ℝ >= 0, :scale ∈ ℝ >= 0}`."
  [prng scale shape]
  (when (and (number? shape) (number? scale) (>= shape 0) (>= scale 0))
    (->Kixi (kixi.stats.distribution/weibull {:shape shape
                                              :scale scale})
            prng)))
