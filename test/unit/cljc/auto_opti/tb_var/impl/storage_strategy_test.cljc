(ns auto-opti.tb-var.impl.storage-strategy-test
  "Tests for the shared `BucketData` helpers, here the `occupation-rate`.

  The `occupation-rate` is exercised against both storage strategies to check the
  protocol dispatch works uniformly."
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-opti.tb-var.impl.storage-strategy            :as sut]
   [auto-opti.tb-var.impl.storage-strategy.appended   :as opt-tb-appended]
   [auto-opti.tb-var.impl.storage-strategy.contiguous :as opt-tb-contiguous]
   [auto-opti.tb-var.impl.storage-strategy.deltas     :as opt-tb-deltas]))

(deftest occupation-rate-deltas-test
  (testing "In a deltas storage capacity grows with the data, so every slot is occupied."
    ;; nb-set and capacity are both the count of stored deltas, hence a full rate of 1.
    (is (= (sut/nb-set (sut/assoc-date (opt-tb-deltas/make) 3 :v))
           (sut/capacity (sut/assoc-date (opt-tb-deltas/make) 3 :v)))))
  (testing "In a deltas storage every slot is occupied, so the rate is always 1."
    (is (= 1
           (-> (opt-tb-deltas/make)
               (sut/assoc-date 3 :v)
               sut/occupation-rate)))
    (is (= 1
           (-> (opt-tb-deltas/make)
               (sut/assoc-date 3 :v)
               (sut/assoc-date 7 :v)
               sut/occupation-rate)))))

(deftest occupation-rate-contiguous-test
  (testing "A fresh contiguous storage is empty."
    (is (zero? (sut/occupation-rate (opt-tb-contiguous/make)))))
  (testing "The rate reflects the number of set buckets over the slots, from 0 to the last set."
    (is (= #?(:clj 1/5
              :cljs 0.2)
           (-> (opt-tb-contiguous/make)
               (sut/assoc-date 4 :v)
               sut/occupation-rate))))
  (testing "Empty storages, whatever the strategy"
    (is (= [0 0] (map sut/occupation-rate [(opt-tb-contiguous/make) (opt-tb-deltas/make)])))))

(deftest update-after-test
  (doseq [storage [(opt-tb-deltas/make) (opt-tb-contiguous/make) (opt-tb-appended/make)]
          :let [measured (-> storage
                             (sut/assoc-date 2 10)
                             (sut/assoc-date 5 20)
                             (sut/assoc-date 6 nil)
                             (sut/assoc-date 9 30))
                values #(sut/get-measures % [2 3 5 6 9 10])]]
    (testing "Only the values set strictly after the bucket, measured or not, are updated"
      (is (= [10 nil 21 nil 31 nil] (values (sut/update-after measured 2 inc))))
      (is (= [10 nil 21 nil 31 nil] (values (sut/update-after measured 3 inc))))
      (is (= [10 nil 20 nil 31 nil] (values (sut/update-after measured 5 inc)))))
    (testing "Before the first one, all are; from the last one, none is"
      (is (= [11 nil 21 nil 31 nil] (values (sut/update-after measured 0 inc))))
      (is (= [10 nil 20 nil 30 nil]
             (values (sut/update-after measured 9 inc))
             (values (sut/update-after measured 99 inc)))))
    (is (= [nil nil] (sut/get-measures (sut/update-after storage 0 inc) [0 1]))
        "An empty storage")))
