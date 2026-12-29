(ns auto-opti.tb-var.impl.storage-strategy.appended-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-opti.tb-var.impl.storage-strategy          :as opt-tb-ss]
   [auto-opti.tb-var.impl.storage-strategy.appended :as sut]))

(defn- stored
  "The storage where each `[bucket value]` is set, in this order."
  [& measures]
  (reduce (fn [storage [bucket value]] (opt-tb-ss/assoc-date storage bucket value))
          (sut/make)
          measures))

(deftest assoc-date-test
  (testing "In the order of the buckets, only the buckets set are stored, however far they are"
    (is (= [[4 9 31000000] [:a :b :c]]
           ((juxt :buckets :values) (stored [4 :a] [9 :b] [31000000 :c])))))
  (testing "A bucket already set is replaced"
    (is (= [[4 9] [:a :c]] ((juxt :buckets :values) (stored [4 :a] [9 :b] [9 :c]))))
    (is (= [[4 9] [:c :b]] ((juxt :buckets :values) (stored [4 :a] [9 :b] [4 :c])))))
  (testing "A bucket before the last one is inserted at its place"
    (is (= [[2 4 7 9] [:c :a :d :b]]
           ((juxt :buckets :values) (stored [4 :a] [9 :b] [2 :c] [7 :d]))))))

(deftest get-before-test
  (is (= [nil :a :a :a :b :b]
         (map (partial opt-tb-ss/get-before (stored [4 :a] [9 :b])) [3 4 5 8 9 99])))
  (is (nil? (opt-tb-ss/get-before (sut/make) 3))))

(deftest get-after-test
  (is (= [:a :a :b :b :b nil]
         (map (partial opt-tb-ss/get-after (stored [4 :a] [9 :b])) [0 4 5 8 9 10])))
  (is (nil? (opt-tb-ss/get-after (sut/make) 3))))

(deftest get-exact-test
  (is (= [nil :a nil :b nil]
         (map (partial opt-tb-ss/get-exact (stored [4 :a] [9 :b])) [3 4 5 9 10])))
  (is (nil? (opt-tb-ss/get-exact (sut/make) 0))))

(deftest get-measures-test
  (is (= [:a :b nil] (opt-tb-ss/get-measures (stored [10 :a] [11 :b]) (range 10 13)))))

(deftest range-dates-test
  (is (= [10 18] (opt-tb-ss/range-dates (stored [10 :a] [11 :b] [18 :c]))))
  (is (= [nil nil] (opt-tb-ss/range-dates (sut/make)))))

(deftest update-date-test
  (is (= [[3 5] [11 1]]
         ((juxt :buckets :values)
          (-> (stored [3 1])
              (opt-tb-ss/update-date 3 + [10])
              (opt-tb-ss/update-date 5 (fnil inc 0) []))))))

(deftest size-test
  (is (= [0 0] ((juxt opt-tb-ss/nb-set opt-tb-ss/capacity) (sut/make))))
  (is (= [2 2] ((juxt opt-tb-ss/nb-set opt-tb-ss/capacity) (stored [4 :a] [9 :b])))))
