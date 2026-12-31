(ns auto-opti.crit-comp-test
  (:require
   [auto-core.schema    :as core-schema]
   [auto-opti           :as-alias opti]
   [auto-opti.crit-comp :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(defn- direct-eval
  "Helper to compare `crit1` and `crit2` based on map describing the `crit-comp-pars`. For test only, crit-comp-fn once the crit-comp and use it multiple times instead."
  [crit-comp-pars crit1 crit2]
  ((-> crit-comp-pars
       sut/crit-comp-fn)
   crit1
   crit2))

(deftest direct-eval-test
  (testing "Hierarchise"
    (is (= :better
           (direct-eval #::opti{:crit-comp-name :hierarchise
                                :order [#::opti{:crit-comp-name :smaller
                                                :crit-name :a}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :b}]}
                        {:a 12
                         :b 2
                         :c 100}
                        {:a 13
                         :b 2
                         :c 100}))
        "If crit1 is better on first criteria")
    (is (= :better
           (direct-eval #::opti{:order [#::opti{:crit-comp-name :smaller
                                                :crit-name :b}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :a}]
                                :crit-comp-name :hierarchise}
                        {:a 12
                         :b 2
                         :c 100}
                        {:a 13
                         :b 2
                         :c 100}))
        "If crit1 is better on second criteria")
    (is (= :worse
           (direct-eval #::opti{:order [#::opti{:crit-comp-name :smaller
                                                :crit-name :b}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :a}]
                                :crit-comp-name :hierarchise}
                        {:a 13
                         :b 2
                         :c 100}
                        {:a 12
                         :b 2
                         :c 100}))
        "If crit2 is better on second criteria")
    (is (= :equal
           (direct-eval #::opti{:order [#::opti{:crit-comp-name :smaller
                                                :crit-name :b}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :a}]
                                :crit-comp-name :hierarchise}
                        {:a 13
                         :b 2
                         :c 100}
                        {:a 13
                         :b 2
                         :c 100}))
        "crit2=crit1")
    (is (= :better
           (direct-eval #::opti{:order [#::opti{:crit-comp-name :smaller
                                                :crit-name :b}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :a}
                                        #::opti{:crit-comp-name :smaller
                                                :crit-name :c}]
                                :crit-comp-name :hierarchise}
                        {:a 13
                         :b 2
                         :c 100}
                        {:a 13
                         :b 2
                         :c 101}))
        "Last criteria is examined"))
  (testing "weighted sum"
    (is (= :better
           (direct-eval #::opti{:weights {:a 10
                                          :b 100}
                                :crit-comp-name :weighted-sum}
                        {:a 12
                         :b 2}
                        {:a 13
                         :b 4}))
        "weights makes crit1 better")
    (is (= :better
           (direct-eval #::opti{:weights {:a 10
                                          :b 100}
                                :crit-comp-name :weighted-sum}
                        {:a 2
                         :b 2}
                        {:a 3
                         :b 3}))
        "weights makes crit1 better")
    (is (= :worse
           (direct-eval #::opti{:weights {:a -10
                                          :b -100}
                                :crit-comp-name :weighted-sum}
                        {:a 2
                         :b 2}
                        {:a 3
                         :b 3}))
        "weights makes crit2 better")
    (testing "Without one of the weighted criteria, not comparable, rather than counted as 0"
      (doseq [missing [nil
                       {}
                       {:a 1}
                       {:a 1
                        :b nil}]
              :let [compare-by-weights (partial direct-eval
                                                #::opti{:weights {:a 10
                                                                  :b 100}
                                                        :crit-comp-name :weighted-sum})
                    complete {:a 12
                              :b 2}]]
        (is (= [:nc :nc]
               [(compare-by-weights missing complete) (compare-by-weights complete missing)])
            missing)))
    (testing "Missing weight are ignored"
      (is (= :equal
             (direct-eval #::opti{:weights {:a -10}
                                  :crit-comp-name :weighted-sum}
                          {:a 2
                           :b 2}
                          {:a 2
                           :b 3})))
      (is (= :equal
             (direct-eval #::opti{:weights {:a -10
                                            :b nil}
                                  :crit-comp-name :weighted-sum}
                          {:a 2
                           :b 2}
                          {:a 2
                           :b 3})))))
  (testing "Strict"
    (is (= :equal
           (direct-eval #::opti{:crit-comp-name :strict
                                :crit-names [:a :b]}
                        {:a 10
                         :b 15
                         :c 25}
                        {:a 10
                         :b 15
                         :c 25}))
        "Equality")
    (is (= :worse
           (direct-eval #::opti{:crit-comp-name :strict
                                :crit-names [:b :a]}
                        {:a 11
                         :b 15
                         :c 25}
                        {:a 10
                         :b 15
                         :c 25}))
        "Worst")
    (is (= :better
           (direct-eval #::opti{:crit-comp-name :strict
                                :crit-names [:b :a]}
                        {:a 9
                         :b 15
                         :c 25}
                        {:a 10
                         :b 15
                         :c 25}))
        "Better")
    (is (= :nc
           (direct-eval #::opti{:crit-comp-name :strict
                                :crit-names [:b :a]}
                        {:a 11
                         :b 15
                         :c 25}
                        {:a 10
                         :b 16
                         :c 25}))
        "Non comparable")
    (is (= :nc
           (direct-eval #::opti{:crit-comp-name :strict
                                :crit-names [:b :a]}
                        {:a 10
                         :c 25}
                        {:a 10
                         :b 15
                         :c 25}))
        "A missing component is not comparable, as for smaller and bigger"))
  (testing "smaller"
    (is (= :better (direct-eval #::opti{:crit-comp-name :smaller} 12 20)) "crit1 is smaller")
    (is (= :equal (direct-eval #::opti{:crit-comp-name :smaller} 12 12)) "criteria are equal")
    (is (= :worse (direct-eval #::opti{:crit-comp-name :smaller} 20 12)) "crit2 is smaller")
    (is (= :nc (direct-eval #::opti{:crit-comp-name :smaller} nil 12))
        "nil crit1 is not comparable")
    (is (= :nc (direct-eval #::opti{:crit-comp-name :smaller} 12 nil))
        "nil crit2 is not comparable")
    (is (= :nc (direct-eval #::opti{:crit-comp-name :smaller} nil nil))
        "two nil are not comparable"))
  (testing "bigger"
    (is (= :worse (direct-eval #::opti{:crit-comp-name :bigger} 12 20)) "crit2 is bigger")
    (is (= :equal (direct-eval #::opti{:crit-comp-name :bigger} 12 12)) "criteria are equal")
    (is (= :better (direct-eval #::opti{:crit-comp-name :bigger} 20 12)) "crit1 is bigger")
    (is (= :nc (direct-eval #::opti{:crit-comp-name :bigger} nil 12)) "nil crit1 is not comparable")
    (is (= :nc (direct-eval #::opti{:crit-comp-name :bigger} 12 nil))
        "nil crit2 is not comparable")))

(deftest crit-comp-fn-test
  (testing "An unknown crit-comp-name yields no comparator."
    (is (nil? (sut/crit-comp-fn #::opti{:crit-comp-name :does-not-exist}))))
  (testing "An explicit empty registry yields no comparator even for a known name."
    (is (nil? (sut/crit-comp-fn #::opti{:registry {}
                                        :crit-comp-name :smaller}))))
  (testing "The detailed refusal comes from valid-crit-comp."
    (is (nil? (sut/valid-crit-comp #::opti{:crit-comp-name :smaller})))
    (is (= {:error :not-found
            :crit-comp-name :does-not-exist}
           (sut/valid-crit-comp #::opti{:crit-comp-name :does-not-exist})))
    (is (= {:error :not-found
            :crit-comp-name :smaller}
           (sut/valid-crit-comp #::opti{:registry {}
                                        :crit-comp-name :smaller}))))
  (testing "The default registry validates against the registry schema names being keywords."
    (is (every? keyword? (keys sut/default-registry)))))

(deftest params-schema-test
  (testing "Each params-schema validates the qualified keys its comparator reads."
    (is (nil? (core-schema/validate-data-humanize (get-in sut/default-registry
                                                          [:hierarchise :params-schema])
                                                  #::opti{:crit-comp-name :hierarchise
                                                          :order [#::opti{:crit-comp-name :smaller
                                                                          :crit-name :a}]})))
    (is (nil? (core-schema/validate-data-humanize (get-in sut/default-registry
                                                          [:weighted-sum :params-schema])
                                                  #::opti{:crit-comp-name :weighted-sum
                                                          :weights {:a 1
                                                                    :b 2.5}})))
    (is (nil? (core-schema/validate-data-humanize (get-in sut/default-registry
                                                          [:strict :params-schema])
                                                  #::opti{:crit-comp-name :strict
                                                          :crit-names [:a :b]}))))
  (testing "A missing qualified key is reported."
    (is (some? (core-schema/validate-data-humanize (get-in sut/default-registry
                                                           [:weighted-sum :params-schema])
                                                   {:weights {:a 1}})))))

(deftest invalid-params-test
  (testing
    "Parameters out of their schema build no comparator, the errors are given field by field."
    (doseq [[pars field] [[#::opti{:crit-comp-name :strict} ::opti/crit-names]
                          [#::opti{:crit-comp-name :weighted-sum} ::opti/weights]
                          [#::opti{:crit-comp-name :weighted-sum
                                   :weights {:a "x"}}
                           ::opti/weights]
                          [#::opti{:crit-comp-name :hierarchise} ::opti/order]]]
      (is (nil? (sut/crit-comp-fn pars)) pars)
      (let [{:keys [crit-comp-name params]} (sut/valid-crit-comp pars)]
        (is (= (::opti/crit-comp-name pars) crit-comp-name))
        (is (contains? (:error params) field) pars))))
  (testing "The comparators of a hierarchy are validated when it is built, by position."
    (let [pars #::opti{:crit-comp-name :hierarchise
                       :order [#::opti{:crit-comp-name :smaller
                                       :crit-name :a}
                               #::opti{:crit-comp-name :non-existing
                                       :crit-name :b}]}]
      (is (nil? (sut/crit-comp-fn pars)))
      (is (= {:crit-comp-name :hierarchise
              :order {1 {:error :not-found
                         :crit-comp-name :non-existing}}}
             (sut/valid-crit-comp pars)))))
  (testing "A comparator of the user without parameters schema is built."
    (is (= :equal
           ((sut/crit-comp-fn #::opti{:registry {:same {:f (fn [_] (constantly :equal))}}
                                      :crit-comp-name :same})
            1
            2)))))
