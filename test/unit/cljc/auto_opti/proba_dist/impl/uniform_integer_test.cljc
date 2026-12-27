(ns auto-opti.proba-dist.impl.uniform-integer-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-opti.maths                            :as opt-maths]
   [auto-opti.prng.impl.xoroshiro128           :as opt-prng-xoro]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]
   [auto-opti.proba-dist.impl.uniform-integer  :as sut]))

(def seed #uuid "9fa7b74d-2414-4815-9cfd-a7b9af715b6a")

(deftest uniform-test
  (testing "Uniform distribution returns elements in the range"
    (is (every? int?
                (repeatedly 10
                            (fn []
                              (-> (opt-prng-xoro/make seed)
                                  (sut/make 2 60)
                                  opt-distribution-prot/draw))))))
  (testing "The median is the smallest value reaching half of the draws"
    (is (= 30 (opt-distribution-prot/median (sut/make (opt-prng-xoro/make seed) 2 60))))
    (is (= 2 (opt-distribution-prot/median (sut/make (opt-prng-xoro/make seed) 2 3)))))
  (let [d (sut/make (opt-prng-xoro/make seed) 1 7)]
    (testing "The cumulative of a die: the share of the values up to `x`, included"
      (is (every? true?
                  (map #(opt-maths/approx= 1e-12 (/ %1 6.0) (opt-distribution-prot/cumulative d %2))
                       [0 1 1 2 5 6 6]
                       [0.9 1 1.5 2 5 6 7]))))
    (testing "The quantiles of a die are values drawn"
      (is (= [1 1 2 3 4 5 6 6]
             (map #(opt-distribution-prot/quantile d %) [0 0.1 0.25 0.5 0.6 0.75 0.99 1]))))
    (testing "minimum and maximum, `b` is excluded"
      (is (= [1 6] [(opt-distribution-prot/minimum d) (opt-distribution-prot/maximum d)])))
    (testing "Summary"
      (is (= {:iqr 3
              :min 1
              :q1 2
              :median 3
              :q3 5
              :max 6}
             (opt-distribution-prot/summary d))))))
