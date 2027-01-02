(ns auto-opti.prng.impl.built-in-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-opti.prng.impl.built-in    :as sut]
   [auto-opti.prng.impl.test-suites :as opt-prng-tests]
   [auto-opti.prng.stateful         :as opt-prng-stateful]
   [auto-opti.prng.stateful-test    :as opt-prng-stateful-test]))

(deftest built-in-test
  (testing "Is built-in a stateful prng?" (opt-prng-stateful-test/test-non-repeatable (sut/make))))

(deftest refused-test
  ;; It has no seed: whatever supposes one is refused (REQ-PRN-024)
  (doseq [f [opt-prng-stateful/copy
             opt-prng-stateful/from-seed
             opt-prng-stateful/reset
             opt-prng-stateful/uuid-seed]]
    (is (thrown-with-msg? #?(:clj clojure.lang.ExceptionInfo
                             :cljs ExceptionInfo)
                          #"Not implemented"
                          (f (sut/make))))))

(deftest range-test
  (let [prng (sut/make)]
    (is (every? #(and (int? %) (<= 10 % 19))
                (repeatedly 1000 #(opt-prng-stateful/rnd-int prng 10 20)))
        "Integers are in [10 ; 20[")
    (is (every? #(and (double? %) (<= 10.0 %) (< % 20.0))
                (repeatedly 1000 #(opt-prng-stateful/rnd-double prng 10.0 20.0)))
        "Doubles are in [10 ; 20[")
    (is (identical? prng (opt-prng-stateful/jump prng)) "Jump returns the generator")))

(deftest test-uniformity
  (is (nil? (opt-prng-tests/dstb-uniformity (opt-prng-stateful/as-ints (sut/make) 100000 0 10) 3))
      "Uniformity of test is below 3"))
