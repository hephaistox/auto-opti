(ns auto-opti.random-value-test
  (:require
   [auto-opti              :as-alias opti]
   #?@(:clj [[clojure.test :refer [deftest is]]]
       :cljs [[cljs.test :refer [deftest is] :include-macros true]])
   [auto-opti.random-value :as sut]))

(def uniform-int
  #::opti{:dstb-name :uniform-int
          :a 3
          :b 9
          :seed #uuid "55008b82-85ca-4439-a629-89e227b4a565"})

(deftest random-value-test
  (is (= [12 12] (repeatedly 2 #(sut/value (sut/random-value 12)))) "A number is a literal")
  (is (= :red (sut/value (sut/random-value :red))) "A category is a literal")
  (is (every? #(<= 3 % 8) (repeatedly 100 #(sut/value (sut/random-value uniform-int))))
      "A map is a distribution, each value is a draw")
  (is (= (let [v (sut/random-value uniform-int)] (doall (repeatedly 5 #(sut/value v))))
         (let [v (sut/random-value uniform-int)] (doall (repeatedly 5 #(sut/value v)))))
      "The same seed draws the same values")
  (is (nil? (sut/random-value nil)) "Nothing describes no random value")
  (is (nil? (sut/random-value #::opti{:dstb-name :unknown})) "A map that builds no distribution"))
