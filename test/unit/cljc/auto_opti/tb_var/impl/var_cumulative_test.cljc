(ns auto-opti.tb-var.impl.var-cumulative-test
  (:require
   [auto-opti.tb-var.impl.storage-strategy.contiguous :as opt-tb-contiguous]
   [auto-opti.tb-var.impl.storage-strategy.deltas     :as opt-tb-deltas]
   [auto-opti.tb-var.impl.var-cumulative              :as sut]
   [auto-opti.tb-var.protocol                         :as opt-tb-protocol]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(defn- measures
  [tb bucket-datas]
  (reduce (fn [tb [b d]] (opt-tb-protocol/measure tb b d)) tb bucket-datas))

(defn- totals
  "The values at `buckets` after `bucket-datas`, checked to be the same whatever the storage."
  [default-value bucket-datas buckets]
  (let [[deltas contiguous :as by-storage]
        (for [storage [(opt-tb-deltas/make) (opt-tb-contiguous/make)]]
          (let [tb (measures (sut/make storage default-value) bucket-datas)
                values (opt-tb-protocol/get-measures tb buckets)]
            (is (= values (map #(opt-tb-protocol/get-measure tb %) buckets)))
            values))]
    (is (= deltas contiguous) (str "Same values for both storages " by-storage))
    deltas))

(deftest empty-test
  (is (= 10 (opt-tb-protocol/default (sut/make (opt-tb-deltas/make) 10))))
  (is (= [10 10 10] (totals 10 [] [-1 0 5])) "The default value everywhere"))

(deftest in-order-test
  (is (= [0 1 1 2 3 3 3] (totals 0 [[0 1] [1 0] [2 1] [3 1]] [-1 0 1 2 3 4 100]))
      "The running total, the last one holding after the last measure"))

(deftest gaps-test
  (is (= [10 10 11 11 11 14 14] (totals 10 [[2 1] [5 3]] (range 7)))
      "The buckets skipped keep the last total"))

(deftest same-bucket-test
  (is (= [2 5] (totals 0 [[0 2] [1 1] [1 2]] [0 1])) "Measures at the same bucket add up"))

(deftest out-of-order-test
  (testing "A measure before the last measured bucket changes it and every later one"
    (is (= [1 1 6 7] (totals 0 [[0 1] [3 1] [2 5]] (range 4))))
    (is (= [0 5 5 6 9 9] (totals 0 [[3 1] [4 3] [1 5]] (range 6))) "Even before the first measure")
    (is (= [1 1 6 7 9] (totals 0 [[0 1] [3 1] [2 5] [4 2]] (range 5))) "Then in order again"))
  (is (= (totals 0 [[0 1] [2 5] [3 1]] (range 5)) (totals 0 [[3 1] [0 1] [2 5]] (range 5)))
      "The order of the measures does not matter"))

(deftest persistent-test
  (let [tb (measures (sut/make (opt-tb-contiguous/make) 0) [[0 1]])
        _ (opt-tb-protocol/measure tb 1 1)]
    (is (= 1 (opt-tb-protocol/get-measure tb 1)) "A measure leaves the previous tb-var unchanged")))
