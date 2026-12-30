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

(deftest keyword-address-test
  (is (= ["8d202685-e561-15de-737d-53f76d9e3da8"
          "49d771d0-cb35-7843-84c1-d1a841a0b95f"
          "c3be848f-04ae-2efe-67af-94c6fec4ca15"]
         (map #(str (sut/at-address root %)) [[2] [:evaluation] [:evaluation 2 :demand-client-a]]))
      "The same seeds in Clojure and in ClojureScript")
  (is (= (sut/at-address root [:evaluation 2])
         (-> root
             (sut/child :evaluation)
             (sut/child 2)))
      "Keywords and numbers are mixed")
  (let [addresses [[:a] [:b] [:ab] [:ba] [:a :b] [:b :a] [:a/b] [:b/a] [:é] [:a 0] [0 :a] [0] [97]]]
    (is (= (count addresses) (count (set (map #(sut/at-address root %) addresses))))
        "Other names, another order or another namespace give another seed")))

(deftest common-random-numbers-test
  (let [draws (fn [n address]
                (let [prng (opt-prng/prng #::opti{:seed (sut/at-address root address)})]
                  (vec (repeatedly n #(opt-prng/as-int prng 0 1000)))))
        evaluate (fn [nb-breakdowns replication]
                   (draws nb-breakdowns [:evaluation replication :breakdown])
                   (draws 20 [:evaluation replication :demand]))]
    (is (= (evaluate 1 2) (evaluate 50 2))
        "Two solutions see the same demand, even if one draws more breakdowns")
    (is (not= (evaluate 1 2) (evaluate 1 3)) "Another replication sees another demand")
    (is (= 4
           (count (set (map #(draws 20 %)
                            [[:evaluation 2 :demand]
                             [:evaluation 2 :breakdown]
                             [:optimization 2]
                             [:optimization 3]]))))
        "Random variables and runs have their own draws")))

(deftest independent-variables-test
  (let [draws (fn [k variable]
                (let [prng (opt-prng/prng #::opti{:seed (sut/at-address root
                                                                        [:evaluation k variable])})]
                  (opt-prng/as-int prng 0 10)))
        same (count (filter #(= (draws % :demand-a) (draws % :demand-b)) (range 5000)))]
    (is (< 400 same 600)
        "Two variables of neighbour names are equal one time in ten, as for independent draws")))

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
