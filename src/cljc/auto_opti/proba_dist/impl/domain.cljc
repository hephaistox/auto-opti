(ns auto-opti.proba-dist.impl.domain
  "The domain of the parameters of each distribution of `auto-opti.proba-dist.registry`, to tell which parameter is refused
  and what was expected."
  {:no-doc true}
  (:require
   [auto-core.schema                     :as core-schema]
   [auto-opti                            :as-alias opti]
   [auto-opti.proba-dist.impl.category   :as opt-category]
   [auto-opti.proba-dist.impl.kixi-stats :as opt-kixi-stats]))

(def ^:private positive [:and number? [:> 0]])

(def ^:private probability [:and number? [:>= 0] [:<= 1]])

(def ^:private alphas
  [:fn {:error/message "should be numbers >= 0, one of them at least > 0"}
   opt-kixi-stats/valid-alphas?])

(def domains
  "For each distribution, the Malli schema of each of its parameters."
  {:bernoulli {::opti/p probability}
   :beta {::opti/alpha positive
          ::opti/beta positive}
   :beta-binomial {::opti/n pos-int?
                   ::opti/alpha positive
                   ::opti/beta positive}
   :binomial {::opti/n nat-int?
              ::opti/p probability}
   :categorical {::opti/category-probabilities
                 [:fn {:error/message "should give each category its weight, a number >= 0"}
                  opt-category/valid-categories?]}
   :cauchy {::opti/location number?
            ::opti/scale positive}
   :chi-squared {::opti/k pos-int?}
   :dirichlet {::opti/alphas alphas}
   :dirichlet-multinomial {::opti/n pos-int?
                           ::opti/alphas alphas}
   :exponential {::opti/rate positive}
   :exponential-integer {::opti/rate positive}
   :f {::opti/d1 positive
       ::opti/d2 positive}
   :gamma {::opti/shape positive
           ::opti/scale positive}
   :log-normal {::opti/location number?
                ::opti/scale positive}
   :multinomial {::opti/n pos-int?
                 ::opti/probs [:fn {:error/message "should be numbers of [0 ; 1], of sum 1"}
                               opt-kixi-stats/valid-probs?]}
   :normal {::opti/location number?
            ::opti/scale positive}
   :normal-integer {::opti/location number?
                    ::opti/scale positive}
   :pareto {::opti/scale positive
            ::opti/shape positive}
   :poisson {::opti/lambda positive}
   :t {::opti/v positive}
   :uniform {::opti/a number?
             ::opti/b number?}
   :uniform-int {::opti/a int?
                 ::opti/b int?}
   :weibull {::opti/shape positive
             ::opti/scale positive}})

(defn- ordered?
  "Whether the bounds `a` and `b`, if any, are in this order."
  [{::opti/keys [a b]}]
  (or (not (number? a)) (not (number? b)) (< a b)))

(defn problems
  "The errors of the `params` out of the domain of `dstb-name`, parameter by parameter; `nil` when there is none, or when
  the domain is not known. A missing parameter is refused as `nil` is."
  [dstb-name params]
  (when-let [domain (get domains dstb-name)]
    (core-schema/validate-data-humanize [:and
                                         (into [:map] domain)
                                         [:fn {:error/message "should be larger than :auto-opti/a"
                                               :error/path [::opti/b]}
                                          ordered?]]
                                        (into {} (map (fn [k] [k (get params k)])) (keys domain)))))
