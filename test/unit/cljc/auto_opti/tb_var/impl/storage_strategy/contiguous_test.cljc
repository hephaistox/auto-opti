(ns auto-opti.tb-var.impl.storage-strategy.contiguous-test
  (:require
   [auto-opti.tb-var.impl.storage-strategy            :as opt-tb-ss]
   [auto-opti.tb-var.impl.storage-strategy.contiguous :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(deftest assoc-date-test
  (testing "Contiguous is updated."
    (is (= [nil :v] (:contiguous (opt-tb-ss/assoc-date (sut/make) 1 :v))))
    (is (= [:a :c]
           (:contiguous
            (reduce (fn [s [k v]] (opt-tb-ss/assoc-date s k v)) (sut/make) [[0 :a] [1 :b] [1 :c]])))
        "Appended, then replaced"))
  (testing "An element outside the bounds extends the contiguous."
    (is (= [nil nil nil :v] (:contiguous (opt-tb-ss/assoc-date (sut/make) 3 :v)))))
  (testing "A non existing element turned into a non nil value."
    (is (= 1 (opt-tb-ss/nb-set (opt-tb-ss/assoc-date (sut/make) 3 :v)))))
  (testing "An already existing element is not changing the number of elements."
    (is (= 1
           (opt-tb-ss/nb-set (-> (sut/make)
                                 (opt-tb-ss/assoc-date 3 :v)
                                 (opt-tb-ss/assoc-date 3 :v)))))))

(deftest get-after-test
  (testing "A non existing element returns nil."
    (is (nil? (-> (sut/make)
                  (opt-tb-ss/get-after 2)))))
  (testing "Get an existing element."
    (is (= :foo
           (-> (sut/make)
               (opt-tb-ss/assoc-date 2 :foo)
               (opt-tb-ss/get-after 2)))))
  (testing "The element does not exist, but one other is set afterwhile."
    (is (= :foo
           (-> (sut/make)
               (opt-tb-ss/assoc-date 4 :foo)
               (opt-tb-ss/get-after 2))))))

(deftest get-before-test
  (testing "A non existing element returns nil."
    (is (nil? (-> (sut/make)
                  (opt-tb-ss/get-before 2)))))
  (testing "Get an existing element."
    (is (= 3
           (-> (sut/make)
               (opt-tb-ss/assoc-date 2 3)
               (opt-tb-ss/get-before 2)))))
  (testing "The element does not exist, but one other is set beforewhile."
    (is (= :foo
           (-> (sut/make)
               (opt-tb-ss/assoc-date 4 :foo)
               (opt-tb-ss/get-before 6))))))

(deftest get-measures-test
  (testing "An empty range is returning nils."
    (is (= [nil nil nil nil]
           (-> (sut/make)
               (opt-tb-ss/get-measures (range 3 7))))))
  (testing "A range is returned."
    (is (= [nil 1 3 2]
           (-> (sut/make)
               (opt-tb-ss/assoc-date 4 1)
               (opt-tb-ss/assoc-date 5 3)
               (opt-tb-ss/assoc-date 6 2)
               (opt-tb-ss/get-measures (range 3 7)))))))

(deftest range-dates-test
  (is (= [2 5]
         (-> (sut/make)
             (opt-tb-ss/assoc-date 2 10)
             (opt-tb-ss/assoc-date 5 7)
             opt-tb-ss/range-dates)))
  (testing "Only one value returns a zero length interval."
    (is (= [5 5]
           (-> (sut/make)
               (opt-tb-ss/assoc-date 5 7)
               opt-tb-ss/range-dates))))
  (testing "Only one value returns a zero length interval."
    (is (= [nil nil]
           (-> (sut/make)
               opt-tb-ss/range-dates)))))

(deftest update-date-test
  (is (= 2
         (-> (sut/make)
             (opt-tb-ss/update-date 4 (fnil inc 0) [])
             (opt-tb-ss/update-date 4 (fnil inc 0) [])
             (opt-tb-ss/get-exact 4))))
  (testing "An element outside the bounds extends the contiguous."
    (is (= [nil nil nil :v] (:contiguous (opt-tb-ss/update-date (sut/make) 3 (constantly :v) []))))
    (is (= 1 (opt-tb-ss/nb-set (opt-tb-ss/update-date (sut/make) 3 (constantly :v) []))))))

(deftest occupation-rate-test
  (is (= 0
         (-> (sut/make)
             opt-tb-ss/occupation-rate)))
  (is (= #?(:clj 1/4
            :cljs 0.25)
         (-> (sut/make)
             (opt-tb-ss/assoc-date 3 10)
             opt-tb-ss/occupation-rate)))
  (is (= 1
         (-> (sut/make)
             (opt-tb-ss/assoc-date 0 10)
             (opt-tb-ss/assoc-date 1 10)
             opt-tb-ss/occupation-rate))))
