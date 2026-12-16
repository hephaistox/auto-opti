(ns auto-opti.prng.impl.xoro-generators-jvm-test
  (:require
   [auto-opti.prng.impl.xoro-generators-jvm :as sut]
   [clojure.test                            :refer [deftest is testing]]))

(deftest test-remainder-unsigned
  (testing "remainder-unsigned with known values"
    (is (= 2 (sut/remainder-unsigned 100 7)) "100 % 7 should be 2")
    (is (= 456912 (sut/remainder-unsigned 123456789 999999)) "123456789 % 999999 should be 456795")
    (is (= 57 (sut/remainder-unsigned 12345 256)) "12345 % 256 should be 57")
    (is (= 0 (sut/remainder-unsigned 100 10)) "Exact division should give 0")
    (is (= 5 (sut/remainder-unsigned -1 10)) "Unsigned -1 % 10 should be 5")))
