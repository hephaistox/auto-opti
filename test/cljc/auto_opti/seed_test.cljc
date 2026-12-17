(ns auto-opti.seed-test
  (:require
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])
   [auto-opti         :as-alias opti]
   [auto-opti.prng    :as opt-prng]
   [auto-opti.seed    :as sut]
   [xoroshiro128.core :as xoro]))

(def ^:private root #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(deftest child-test
  (is (uuid? (sut/child root 0)) "A child seed is a uuid")
  (is (= (sut/child root 7) (sut/child root 7)) "The same address gives the same seed")
  (is (= 1000 (count (set (map #(sut/child root %) (range 1000))))) "Children have distinct seeds")
  (is (not= (sut/child root 0) (sut/child (sut/child root 0) 0)) "A grandchild is not its parent")
  (is (= (sut/child (sut/child root 3) 5) (sut/at-address root [3 5]))
      "The seed at an address is the child of the child")
  (is (= root (sut/at-address root [])) "The empty address is the root"))

(deftest child-portable-test
  (is (= ["a7ca1c09-4a53-3733-28ae-01c9e0cc5ddf"
          "6750d676-af3b-e94b-a5e7-cf7607445c38"
          "f3a632c1-bca8-528f-af7f-fcddabce8b5e"
          "11b2ec38-04a6-10b7-eb25-65d5900b647c"]
         (conj (mapv #(str (sut/child root %)) [0 1 1000000]) (str (sut/at-address root [3 5]))))
      "The same seeds in Clojure and in ClojureScript"))

(deftest independent-children-test
  (let [first-draw #(opt-prng/as-int (opt-prng/prng #::opti{:seed (sut/child root %)}) 0 10)]
    (is
     (let [counts (vals (frequencies (map first-draw (range 10000))))
           chi2 (reduce + (map #(/ (* (- % 1000) (- % 1000)) 1000.0) counts))]
       (and (= 10 (count counts)) (< chi2 21.67)))
     "The first draws of neighbour children are uniform (chi-squared, 9 degrees of freedom, 1% risk)")
    (is
     (let [xs (map first-draw (range 5000))
           pairs (map vector xs (rest xs))
           same (count (filter (fn [[a b]] (= a b)) pairs))]
       (< 400 same 600))
     "The first draws of two neighbour children are equal one time in ten, as for independent draws")))

(deftest halves-test
  (is (every? (fn [u] (= (map str (xoro/uuid->seed128 u)) (map str (sut/halves u))))
              (concat [#uuid "e8971453-69c4-499f-a010-53e1e145ee7f"
                       #uuid "00000000-0000-0000-0000-000000000000"
                       #uuid "ffffffff-ffff-ffff-ffff-ffffffffffff"
                       #uuid "80000000-0000-8000-8000-000080000000"
                       #uuid "7fffffff-ffff-7fff-7fff-ffff7fffffff"]
                      (repeatedly 2000 random-uuid)))
      "The halves of a uuid are the ones of the library"))

(deftest from-halves-test
  (is (every? #(= % (apply sut/from-halves (sut/halves %))) (repeatedly 200 random-uuid))
      "A seed is rebuilt from its halves"))
