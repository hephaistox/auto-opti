(ns auto-opti.proba-dist.impl.kixi-stats
  "Proxy for kixi-stats distributions.

  Each draw is seeded from `prng`, so kixi distributions are reproducible like the others.

  kixi-stats draws every distribution, but knows the cumulative probability and the quantiles of a few only, and the
  bounds of none: what it lacks is computed here (REQ-LOI-008).

  See the [github repo](https://github.com/MastodonC/kixi.stats)."
  {:no-doc true}
  (:require
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.maths.gamma                      :as opt-gamma]
   [auto-opti.prng.stateful                    :as opt-prng-stateful]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]
   [kixi.stats.distribution                    :as kixi-distribution]))

(def ^:private seed-bound
  "Upper bound (excluded) of the seed drawn from `prng` for each kixi draw: an int, identical in clj and cljs."
  2147483647)

;; ********************************************************************************
;; Laws: `{:lower :upper :cdf :inverse}`, the bounds of the draws, the cumulative probability of a value between them,
;; and the quantile of a probability strictly between 0 and 1. The bounds are treated once, in `Kixi`.
;; ********************************************************************************

(defn- kixi-law
  "The law kixi-stats computes, with the bounds it lacks."
  [kixi-object lower upper]
  {:lower lower
   :upper upper
   :cdf #(kixi-distribution/cdf kixi-object %)
   :inverse #(kixi-distribution/quantile kixi-object %)})

(defn- first-integer
  "The first integer of `]low;high]` for which `reached?`, that stays true once it is; `high` is supposed to reach it."
  [reached? low high]
  (loop [low low
         high high]
    (if (<= (- high low) 1)
      high
      (let [middle (quot (+ low high) 2)]
        (if (reached? middle) (recur low middle) (recur middle high))))))

(defn- binomial-law
  [n p]
  (let [cdf (fn [x]
              (let [k (long (opt-maths/floor x))]
                (if (>= k n) 1.0 (opt-gamma/ibeta (- 1.0 p) (- n k) (inc k)))))]
    {:lower (if (== p 1) n 0)
     :upper (if (zero? p) 0 n)
     :cdf cdf
     :inverse (fn [q] (first-integer #(>= (cdf %) q) -1 n))}))

(defn- beta-binomial-law
  [n alpha beta]
  (let [log-beta-parameters (opt-gamma/log-beta alpha beta)
        ;; the cumulative probability of each integer from 0 to n, from the ratio of the probabilities of two neighbours
        cumulated (delay (loop [k 0
                                log-probability (- (opt-gamma/log-beta alpha (+ n beta))
                                                   log-beta-parameters)
                                total 0.0
                                res []]
                           (let [total (+ total (opt-maths/exp log-probability))
                                 res (conj res total)]
                             (if (= k n)
                               res
                               (recur (inc k)
                                      (+ log-probability
                                         (opt-maths/log (/ (* (- n k) (+ k alpha))
                                                           (* (inc k) (+ (- n k 1) beta)))))
                                      total
                                      res)))))
        cdf (fn [x]
              (let [k (long (opt-maths/floor x))] (if (>= k n) 1.0 (min 1.0 (nth @cumulated k)))))]
    {:lower 0
     :upper n
     :cdf cdf
     :inverse (fn [q] (first-integer #(>= (cdf %) q) -1 n))}))

(defn- poisson-law
  [lambda]
  (let [cdf (fn [x]
              (- 1.0 (opt-gamma/lower-regularized-gamma (inc (long (opt-maths/floor x))) lambda)))]
    {:lower 0
     :upper opt-maths/infinity
     :cdf cdf
     :inverse (fn [q]
                (let [reached? #(>= (cdf %) q)
                      high (first (filter reached?
                                          (iterate #(* 2 %)
                                                   (inc (long (opt-maths/floor lambda))))))]
                  (first-integer reached? -1 high)))}))

(defn- gamma-law
  [shape scale]
  {:lower 0
   :upper opt-maths/infinity
   :cdf #(opt-gamma/lower-regularized-gamma shape (/ % scale))
   :inverse #(* scale (opt-gamma/gamma-pinv % shape))})

(defn- beta-law
  [alpha beta]
  {:lower 0
   :upper 1
   :cdf #(opt-gamma/ibeta % alpha beta)
   :inverse (fn [q]
              (let [x (opt-gamma/ibetainv q alpha beta)]
                ;; from the other side near 1, where the inversion loses its digits
                (if (< x 0.5) x (- 1.0 (opt-gamma/ibetainv (- 1.0 q) beta alpha)))))})

(defn- f-law
  "`x = d1 f / (d1 f + d2)` follows a beta distribution of parameters `d1 / 2` and `d2 / 2`."
  [d1 d2]
  (let [a (* 0.5 d1)
        b (* 0.5 d2)]
    {:lower 0
     :upper opt-maths/infinity
     :cdf (fn [x]
            (let [d1x (* d1 x)]
              ;; from the other side beyond the middle, where the ratio is too close to 1 to keep its digits
              (if (< d1x d2)
                (opt-gamma/ibeta (/ d1x (+ d1x d2)) a b)
                (- 1.0 (opt-gamma/ibeta (/ d2 (+ d1x d2)) b a)))))
     :inverse (fn [q]
                (let [x (opt-gamma/ibetainv q a b)
                      ;; computed directly near 1, where `1 - x` loses its digits
                      complement (if (< x 0.5) (- 1.0 x) (opt-gamma/ibetainv (- 1.0 q) b a))]
                  (/ (* d2 x) (* d1 complement))))}))

(defn- weibull-law
  [shape scale]
  {:lower 0
   :upper opt-maths/infinity
   :cdf #(- 1.0 (opt-maths/exp (- (opt-maths/pow (/ % scale) shape))))
   :inverse #(* scale (opt-maths/pow (- (opt-maths/log (- 1.0 %))) (/ 1.0 shape)))})

;; ********************************************************************************
;; Distributions
;; ********************************************************************************

(defrecord Kixi [kixi-object prng law]
  opt-distribution-prot/Distribution
    (draw [_]
      (first (kixi-distribution/sample 1
                                       kixi-object
                                       {:seed (opt-prng-stateful/rnd-int prng 0 seed-bound)})))
    (median [this] (opt-distribution-prot/quantile this 0.5))
    (cumulative [_ p]
      (when-let [{:keys [lower upper cdf]} law]
        (cond
          (< p lower) 0.0
          (>= p upper) 1.0
          :else (cdf p))))
    (minimum [_] (:lower law))
    (maximum [_] (:upper law))
    (quantile [_ x]
      (when-let [{:keys [lower upper inverse]} law]
        (cond
          (<= x 0) lower
          (>= x 1) upper
          :else (inverse x)))))

(defrecord KixiBernoulli [kixi-object prng p]
  opt-distribution-prot/Distribution
    (draw [_]
      (first (kixi-distribution/sample 1
                                       kixi-object
                                       {:seed (opt-prng-stateful/rnd-int prng 0 seed-bound)})))
    (median [this] (opt-distribution-prot/quantile this 0.5))
    (cumulative [_ success?] (if success? 1.0 (- 1.0 p)))
    (minimum [_] (== p 1))
    (maximum [_] (pos? p))
    (quantile [_ x]
      (cond
        (<= x 0) (== p 1)
        (>= x 1) (pos? p)
        :else (> x (- 1.0 p)))))

(defn make-bernoulli
  "Returns a Bernoulli distribution. `{:p ∈ [0 1]}`. Its values are `false`, then `true`, drawn with the probability `p`."
  [prng p]
  (when (and (number? p) (<= 0.0 p 1.0))
    (->KixiBernoulli (kixi-distribution/bernoulli {:p p}) prng p)))

(defn make-beta
  "Returns a beta distribution. `{:alpha ∈ ℝ > 0, :beta ∈ ℝ > 0}`."
  [prng alpha beta]
  (when (and (number? alpha) (number? beta) (pos? alpha) (pos? beta))
    (->Kixi (kixi.stats.distribution/beta {:alpha alpha
                                           :beta beta})
            prng
            (beta-law alpha beta))))

(defn make-beta-binomial
  "Returns a beta distribution. `{:n ∈ ℕ > 0, :alpha ∈ ℝ > 0, :beta ∈ ℝ > 0}`."
  [prng n alpha beta]
  (when (and (pos-int? n) (number? alpha) (number? beta) (pos? alpha) (pos? beta))
    (->Kixi (kixi.stats.distribution/beta-binomial {:n n
                                                    :alpha alpha
                                                    :beta beta})
            prng
            (beta-binomial-law n alpha beta))))

(defn make-binomial
  "Return a binomial distribution. `{:n ∈ ℕ, :p ∈ [0 1]}`."
  [prng n p]
  (when (and (nat-int? n) (number? p) (<= 0.0 p 1.0))
    (->Kixi (kixi-distribution/binomial {:n n
                                         :p p})
            prng
            (binomial-law n p))))

(defn make-cauchy
  "Returns a Cauchy distribution. `{:location ∈ ℝ, :scale ∈ ℝ > 0}`."
  [prng location scale]
  (when (and (number? location) (number? scale) (pos? scale))
    (let [kixi-object (kixi-distribution/cauchy {:location location
                                                 :scale scale})]
      (->Kixi kixi-object
              prng
              (kixi-law kixi-object opt-maths/negative-infinity opt-maths/infinity)))))

(defn make-chi-squared
  "Returns a chi-squared distribution. `{:k ∈ ℕ > 0}`."
  [prng k]
  (when (pos-int? k)
    (let [kixi-object (kixi-distribution/chi-squared {:k k})]
      (->Kixi kixi-object prng (kixi-law kixi-object 0 opt-maths/infinity)))))

(defn valid-alphas?
  "Whether `alphas` are numbers `>= 0`, one of them at least `> 0`."
  [alphas]
  (and (every? #(and (number? %) (>= % 0)) alphas) (some pos? alphas)))

(defn make-dirichlet
  "Returns a Dirichlet distribution. Its draws are vectors: no bound, cumulative probability nor quantile, `nil`. `{:alphas [ℝ >= 0, ...]}`, one of them at least > 0."
  [prng alphas]
  (when (valid-alphas? alphas) (->Kixi (kixi-distribution/dirichlet {:alphas alphas}) prng nil)))

(defn make-dirichlet-multinomial
  "Returns a Dirichlet-multinomial distribution. Its draws are vectors: no bound, cumulative probability nor quantile, `nil`. `{:n ∈ ℕ > 0, :alphas [ℝ >= 0, ...]}`, one of the alphas at least > 0."
  [prng n alphas]
  (when (and (pos-int? n) (valid-alphas? alphas))
    (->Kixi (kixi-distribution/dirichlet-multinomial {:alphas alphas
                                                      :n n})
            prng
            nil)))

(defn make-f
  "Returns an F distribution. `{:d1 ∈ ℝ > 0, :d2 ∈ ℝ > 0}`."
  [prng d1 d2]
  (when (and (number? d1) (number? d2) (pos? d1) (pos? d2))
    (->Kixi (kixi-distribution/f {:d1 d1
                                  :d2 d2})
            prng
            (f-law d1 d2))))

(defn make-gamma-scale
  "Returns a gamma distribution. `{:shape ∈ ℝ > 0, :scale ∈ ℝ > 0}`."
  [prng shape scale]
  (when (and (number? shape) (number? scale) (pos? shape) (pos? scale))
    (->Kixi (kixi-distribution/gamma {:shape shape
                                      :scale scale})
            prng
            (gamma-law shape scale))))

(defn make-log-normal
  "Returns a Log-normal distribution. The parameters are the log of the mean and sd of this distribution. `{:location ∈ ℝ, :scale ∈ ℝ > 0}`."
  [prng location scale]
  (when (and (number? location) (number? scale) (pos? scale))
    (let [kixi-object (kixi.stats.distribution/log-normal {:location location
                                                           :scale scale})]
      (->Kixi kixi-object prng (kixi-law kixi-object 0 opt-maths/infinity)))))

(defn valid-probs?
  "Whether `probs` are probabilities whose sum is 1, up to `1e-9`."
  [probs]
  (and (every? #(and (number? %) (<= 0 % 1)) probs)
       (opt-maths/approx= 1e-9 1.0 (reduce + 0.0 probs))))

(defn make-multinomial
  "Returns a multinomial distribution. Its draws are vectors: no bound, cumulative probability nor quantile, `nil`. `{:n ∈ ℕ > 0, :probs [ℝ >= 0, ...]}` Probabilities should be >= 0 and sum to 1, up to `1e-9`."
  [prng n probs]
  (when (and (pos-int? n) (valid-probs? probs))
    (->Kixi (kixi.stats.distribution/multinomial {:n n
                                                  :probs probs})
            prng
            nil)))

(defn make-pareto
  "Returns a Pareto distribution. `{:scale ∈ ℝ > 0, :shape ∈ ℝ > 0}`."
  [prng scale shape]
  (when (and (number? scale) (number? shape) (pos? scale) (pos? shape))
    (let [kixi-object (kixi.stats.distribution/pareto {:shape shape
                                                       :scale scale})]
      (->Kixi kixi-object prng (kixi-law kixi-object scale opt-maths/infinity)))))

(defn make-poisson
  "Returns a Poisson distribution. `{:lambda ∈ ℝ > 0}`."
  [prng lambda]
  (when (and (number? lambda) (pos? lambda))
    (->Kixi (kixi.stats.distribution/poisson {:lambda lambda}) prng (poisson-law lambda))))

(defn make-t
  "Returns a t distribution. `{:v ∈ ℝ > 0}`."
  [prng v]
  (when (and (number? v) (pos? v))
    (let [kixi-object (kixi.stats.distribution/t {:v v})]
      (->Kixi kixi-object
              prng
              (kixi-law kixi-object opt-maths/negative-infinity opt-maths/infinity)))))

(defn make-weibull
  "Returns a weibull distribution. `{:shape ∈ ℝ > 0, :scale ∈ ℝ > 0}`."
  [prng scale shape]
  (when (and (number? shape) (number? scale) (pos? shape) (pos? scale))
    (->Kixi (kixi.stats.distribution/weibull {:shape shape
                                              :scale scale})
            prng
            (weibull-law shape scale))))
