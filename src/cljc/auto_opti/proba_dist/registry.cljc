(ns auto-opti.proba-dist.registry
  "`(registry)` returns all distributions available in `auto-opti`.

  They are all implementing the `auto-opti.proba.distribution/Distribution` protocol.
  Note that you can enrich them with your own distribution implementations if needed."
  {:no-doc true}
  (:require
   [auto-opti                                     :as-alias opti]
   [auto-opti.proba-dist.impl.category            :as opt-category]
   [auto-opti.proba-dist.impl.exponential         :as opt-expo]
   [auto-opti.proba-dist.impl.exponential-integer :as opt-expo-int]
   [auto-opti.proba-dist.impl.kixi-stats          :as opt-kixi-stats]
   [auto-opti.proba-dist.impl.normal              :as opt-normal]
   [auto-opti.proba-dist.impl.uniform             :as opt-uniform]
   [auto-opti.proba-dist.impl.uniform-integer     :as opt-uniform-int]))

(defn schema [] [:map-of :keyword fn?])

(def registry
  "Distributions registry."
  {:bernoulli (fn [prng {::opti/keys [p]}]
                (opt-kixi-stats/make-bernoulli prng p))
   :beta (fn [prng {::opti/keys [alpha beta]}]
           (opt-kixi-stats/make-beta prng alpha beta))
   :beta-binomial (fn [prng {::opti/keys [n alpha beta]}]
                    (opt-kixi-stats/make-beta-binomial prng n alpha beta))
   :binomial (fn [prng {::opti/keys [n p]}]
               (opt-kixi-stats/make-binomial prng n p))
   :categorical (fn [prng {::opti/keys [category-probabilities]}]
                  (opt-category/make prng category-probabilities))
   :cauchy (fn [prng {::opti/keys [location scale]}]
             (opt-kixi-stats/make-cauchy prng location scale))
   :chi-squared (fn [prng {::opti/keys [k]}]
                  (opt-kixi-stats/make-chi-squared prng k))
   :dirichlet (fn [prng {::opti/keys [alphas]}]
                (opt-kixi-stats/make-dirichlet prng alphas))
   :dirichlet-multinomial (fn [prng {::opti/keys [n alphas]}]
                            (opt-kixi-stats/make-dirichlet-multinomial prng n alphas))
   :exponential (fn [prng {::opti/keys [rate]}]
                  (opt-expo/make prng rate))
   :exponential-integer (fn [prng {::opti/keys [rate]}]
                          (opt-expo-int/make prng rate))
   :f (fn [prng {::opti/keys [d1 d2]}]
        (opt-kixi-stats/make-f prng d1 d2))
   :gamma (fn [prng {::opti/keys [shape scale]}]
            (opt-kixi-stats/make-gamma-scale prng shape scale))
   :log-normal (fn [prng {::opti/keys [location scale]}]
                 (opt-kixi-stats/make-log-normal prng location scale))
   :multinomial (fn [prng {::opti/keys [n probs]}]
                  (opt-kixi-stats/make-multinomial prng n probs))
   :normal (fn [prng {::opti/keys [location scale]}]
             (opt-normal/make prng location scale))
   :normal-integer (fn [prng {::opti/keys [location scale]}]
                     (opt-normal/make-integer prng location scale))
   :pareto (fn [prng {::opti/keys [scale shape]}]
             (opt-kixi-stats/make-pareto prng scale shape))
   :poisson (fn [prng {::opti/keys [lambda]}]
              (opt-kixi-stats/make-poisson prng lambda))
   :t (fn [prng {::opti/keys [v]}]
        (opt-kixi-stats/make-t prng v))
   :uniform (fn [prng {::opti/keys [a b]}]
              (opt-uniform/make prng a b))
   :uniform-int (fn [prng {::opti/keys [a b]}]
                  (opt-uniform-int/make prng a b))
   :weibull (fn [prng {::opti/keys [shape scale]}]
              (opt-kixi-stats/make-weibull prng scale shape))})
