(ns auto-opti.crit-eval-test
  (:require
   [auto-core.schema    :as core-schema]
   [auto-opti           :as-alias opti]
   [auto-opti.crit-comp :as opt-crit-comp]
   [auto-opti.crit-eval :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(deftest default-registry-test
  (is (nil? (core-schema/validate-data-humanize sut/registry-schema sut/default-registry))))

(deftest measures-test
  (let [makespans [10 12 11 30 12]
        criterion (fn [pars] ((sut/crit-eval-fn pars) makespans))]
    (is (= 15 (criterion #::opti{:crit-eval-name :mean})))
    (is (= 12.0
           (criterion #::opti{:crit-eval-name :quantile
                              :quantile 0.5})))
    (is (= 30 (criterion #::opti{:crit-eval-name :max})))
    (is (= 10 (criterion #::opti{:crit-eval-name :min})))
    (testing "The distribution has all of them."
      (is (= {:n 5
              :min 10
              :max 30
              :median 12.0
              :mean 15.0}
             (-> (criterion #::opti{:crit-eval-name :distribution})
                 (select-keys [:n :min :max :median :mean]))))
      (is (= 11.0
             (:q25 (criterion #::opti{:crit-eval-name :distribution
                                      :quantiles {:q25 0.25}})))))))

(deftest one-solution-test (is (= 12 ((sut/crit-eval-fn #::opti{:crit-eval-name :mean}) [12]))))

(deftest criterion-of-a-solution-test
  (is (= 11
         ((sut/crit-eval-fn #::opti{:crit-eval-name :mean
                                    :crit-fn :makespan})
          [{:makespan 10
            :jobs [:a :b]}
           {:makespan 12
            :jobs [:b :a]}]))))

(deftest vector-criterion-test
  (let [solutions [{:cost 10
                    :served 5}
                   {:cost 20
                    :served 3}]]
    (testing "Each component is measured on its own."
      (is (= {:cost 15
              :served 4}
             ((sut/crit-eval-fn #::opti{:crit-eval-name :mean}) solutions))))
    (testing "Each one with its own measure, the others left out."
      (is (= {:served 3}
             ((sut/crit-eval-fn #::opti{:crit-eval-name :components
                                        :components {:served #::opti{:crit-eval-name :min}}})
              solutions))))))

(deftest missing-criterion-test
  (let [mean (sut/crit-eval-fn #::opti{:crit-eval-name :mean})
        costs (sut/crit-eval-fn #::opti{:crit-eval-name :components
                                        :components {:cost #::opti{:crit-eval-name :mean}}})]
    (testing "Without solution, no criterion." (is (nil? (mean []))) (is (nil? (mean nil))))
    (testing "A replication without criterion leaves none, rather than flattering the others."
      (is (nil? (mean [10 nil])))
      (is (nil? (mean [10 "x"])))
      (is (nil? (costs [{:cost 10} nil]))))
    (testing "A failed replication is not given to the criterion of a solution."
      (is (nil? ((sut/crit-eval-fn #::opti{:crit-eval-name :mean
                                           :crit-fn #(+ 1 %)})
                 [10 nil]))))
    (testing "Only the missing component has none."
      (is (= {:cost 15
              :served nil}
             (mean [{:cost 10
                     :served 5}
                    {:cost 20}])))
      (is (= {:cost nil} (costs [{:cost 10} {}]))))))

(deftest compared-test
  (testing "The criteria are compared by `crit-comp`: the best solution depends on the measure."
    (let [steady [20 20 20]
          risky [10 10 31]
          smaller (opt-crit-comp/crit-comp-fn #::opti{:crit-comp-name :smaller})
          compared (fn [pars]
                     (let [criterion (sut/crit-eval-fn pars)]
                       (smaller (criterion steady) (criterion risky))))]
      (is (= :worse (compared #::opti{:crit-eval-name :mean})))
      (is (= :better (compared #::opti{:crit-eval-name :max})))))
  (testing "The measures of a distribution are compared by their names."
    (let [criterion (sut/crit-eval-fn #::opti{:crit-eval-name :distribution})
          robust (opt-crit-comp/crit-comp-fn #::opti{:crit-comp-name :hierarchise
                                                     :order [#::opti{:crit-comp-name :smaller
                                                                     :crit-name :mean}
                                                             #::opti{:crit-comp-name :smaller
                                                                     :crit-name :std-dev}]})]
      (is (= :better (robust (criterion [10 10 10]) (criterion [5 10 15])))))))

(deftest user-registry-test
  (let [registry (assoc sut/default-registry
                        :first
                        {:doc "The first replication"
                         :params-schema :map
                         :f (fn [_] first)})]
    (is (= 10
           ((sut/crit-eval-fn #::opti{:registry registry
                                      :crit-eval-name :first})
            [10 20])))
    (testing "It is also the one of the components."
      (is (= {:cost 10}
             ((sut/crit-eval-fn #::opti{:registry registry
                                        :crit-eval-name :components
                                        :components {:cost #::opti{:crit-eval-name :first}}})
              [{:cost 10} {:cost 20}]))))))

(deftest refused-test
  (testing "Nothing is built, the validation tells why."
    (doseq [[pars error] [[#::opti{:crit-eval-name :non-existing}
                           {:error :not-found
                            :crit-eval-name :non-existing}]
                          [#::opti{:crit-eval-name :mean
                                   :crit-fn 12}
                           {:error :crit-fn-wrong
                            :crit-eval-name :mean}]
                          [#::opti{:crit-eval-name :components
                                   :components {:cost #::opti{:crit-eval-name :mean}
                                                :served #::opti{:crit-eval-name :non-existing}}}
                           {:crit-eval-name :components
                            :components {:served {:error :not-found
                                                  :crit-eval-name :non-existing}}}]]]
      (is (nil? (sut/crit-eval-fn pars)))
      (is (= error (sut/valid-crit-eval pars)))))
  (testing "Parameters out of their schema are given field by field."
    (doseq [[pars field] [[#::opti{:crit-eval-name :quantile} ::opti/quantile]
                          [#::opti{:crit-eval-name :quantile
                                   :quantile 90}
                           ::opti/quantile]
                          [#::opti{:crit-eval-name :distribution
                                   :quantiles {:q90 90}}
                           ::opti/quantiles]
                          [#::opti{:crit-eval-name :components} ::opti/components]]]
      (is (nil? (sut/crit-eval-fn pars)))
      (is (contains? (get-in (sut/valid-crit-eval pars) [:params :error]) field) pars))))
