(ns auto-opti.proba-dist-test
  (:require
   [auto-core.schema     :as core-schema]
   [auto-opti            :as-alias opti]
   #?@(:clj [[clojure.test :refer [deftest is]]]
       :cljs [[cljs.test :refer [deftest is] :include-macros true]])
   [auto-opti.prng       :as opt-prng]
   [auto-opti.proba-dist :as sut]))

(deftest distribution-test
  (is (-> (sut/distribution #::opti{:a 10
                                    :b 20})
          sut/draw
          number?)
      "Is an empty parameter map creating a valid distribution")
  (is (-> (sut/distribution #::opti{:seed #uuid "31bf8660-b31b-4c1c-b440-8ecf82e0a477"
                                    :a 10
                                    :b 20})
          sut/draw
          number?)
      "If seed is provided")
  (is (= 18.984387629225097
         (-> #::opti{:seed #uuid "31bf8660-b31b-4c1c-b440-8ecf82e0a477"
                     :a 10
                     :b 20}
             sut/distribution
             sut/draw))
      "Random")
  (is (= 27.96877525845019
         (-> #::opti{:seed #uuid "31bf8660-b31b-4c1c-b440-8ecf82e0a477"
                     :dstb-name :uniform
                     :a 10
                     :b 30}
             sut/distribution
             sut/draw))
      "Random"))

(deftest as-int-pair-test
  (is (nil? (core-schema/validate-data-humanize [:sequential int?]
                                                (opt-prng/as-int-pair (opt-prng/prng {}) 10 16)))
      "Is generated `as-int` actually an Integer."))

(defn- uniform-0-100
  []
  (sut/distribution #::opti{:dstb-name :uniform
                            :a 0
                            :b 100}))

(deftest summary-test
  (is (= 50.0 (sut/iqr (uniform-0-100))) "Interquartile range is exposed")
  (is (= {:min 0
          :q1 25.0
          :median 50.0
          :q3 75.0
          :max 100
          :iqr 50.0}
         (sut/summary (uniform-0-100)))
      "Summary is exposed"))

(deftest critical-value-test
  (is (= 97.5 (sut/critical-value (uniform-0-100))) "Two-tailed at 5% by default")
  (is (= 5.0 (sut/critical-value (uniform-0-100) 0.05 :<)) "Left-tailed")
  (is (= 95.0 (sut/critical-value (uniform-0-100) 0.05 :>)) "Right-tailed"))

(deftest valid-distribution-test
  (is (nil? (sut/valid-distribution #::opti{:a 10
                                            :b 20}))
      "Default parameters build a distribution")
  (is (= {:error :not-found
          :dstb-name :unknown}
         (sut/valid-distribution #::opti{:dstb-name :unknown}))
      "An unknown name is reported")
  (is (contains? (sut/valid-distribution #::opti{:seed "not-a-uuid"
                                                 :a 10
                                                 :b 20})
                 :prng)
      "An invalid seed is reported")
  (is (= {:error :out-of-domain
          :dstb-name :poisson
          :params {::opti/lambda ["should be larger than 0"]}}
         (-> (sut/valid-distribution #::opti{:dstb-name :poisson
                                             :lambda -1})
             (update :params :error)))
      "Parameters out of the domain are reported, with what was expected")
  (is (= {::opti/b ["should be larger than :auto-opti/a"]}
         (-> (sut/valid-distribution #::opti{:a 3
                                             :b 2})
             (get-in [:params :error])))
      "So are two bounds in the wrong order")
  (is (= {:error :out-of-domain
          :dstb-name :uniform}
         (sut/valid-distribution #::opti{:registry {:uniform (constantly nil)}}))
      "The domain of a distribution of the user is not known"))

(deftest distribution-refused-test
  (is (nil? (sut/distribution #::opti{:dstb-name :unknown})) "An unknown name builds nothing")
  (is (nil? (sut/distribution #::opti{:seed "not-a-uuid"
                                      :a 10
                                      :b 20}))
      "An invalid seed builds nothing")
  (is (nil? (sut/distribution #::opti{:dstb-name :poisson
                                      :lambda -1}))
      "Parameters out of the domain build nothing"))

(deftest normal-quantile-test
  (let [normal (sut/distribution #::opti{:dstb-name :normal
                                         :location 10
                                         :scale 2})
        standard (sut/distribution #::opti{:dstb-name :normal
                                           :location 0
                                           :scale 1})]
    (doseq [p [0.01 0.025 0.25 0.5 0.75 0.975 0.99]]
      (is (= (sut/quantile normal p) (sut/normal-quantile 10 2 p))
          "The quantile of the normal law, with no distribution built (#99)")
      (is (= (sut/quantile standard p) (sut/normal-quantile p)) "The standard law by default"))
    (doseq [alpha [0.01 0.05 0.1]
            tails [:<> :< :>]]
      (is (= (sut/critical-value standard alpha tails) (sut/normal-critical-value alpha tails))
          "The critical value of the standard normal law, with no distribution built (#99)"))
    (is (= (sut/critical-value standard) (sut/normal-critical-value))
        "Two-tailed at 5% by default")))

(deftest out-of-domain-test
  (doseq [params [#::opti{:dstb-name :normal
                          :location 0
                          :scale 0}
                  #::opti{:dstb-name :normal
                          :scale 1}
                  #::opti{:dstb-name :normal-integer
                          :location 0
                          :scale -1}
                  #::opti{:dstb-name :uniform
                          :a 2
                          :b 2}
                  #::opti{:dstb-name :uniform
                          :a 3
                          :b 2}
                  #::opti{:dstb-name :uniform-int
                          :a 3
                          :b 3}
                  #::opti{:dstb-name :uniform-int
                          :a 0.5
                          :b 3}
                  #::opti{:dstb-name :uniform-int}
                  #::opti{:dstb-name :multinomial
                          :n 3
                          :probs [0.4 0.7]}
                  #::opti{:dstb-name :categorical
                          :category-probabilities {:a 1
                                                   :b -1}}
                  #::opti{:dstb-name :dirichlet
                          :alphas []}
                  #::opti{:dstb-name :dirichlet
                          :alphas [0 0]}
                  #::opti{:dstb-name :dirichlet-multinomial
                          :n 0
                          :alphas [1 2]}
                  #::opti{:dstb-name :weibull
                          :shape 0
                          :scale 1}
                  #::opti{:dstb-name :beta}]]
    (is (nil? (sut/distribution params)) params)
    (is (= {:error :out-of-domain
            :dstb-name (::opti/dstb-name params)}
           (dissoc (sut/valid-distribution params) :params))
        params)))
