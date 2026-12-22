(ns auto-opti.prng-test
  (:require
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])
   [auto-opti      :as-alias opti]
   [auto-opti.prng :as sut]))

(deftest prng-test
  (testing "Simple value"
    (is (= 6
           (-> (sut/prng {})
               (sut/as-int 0 10))
           (-> (sut/prng #::opti{:registry nil
                                 :seed nil
                                 :prg-name nil})
               (sut/as-int 0 10)))
        "Returns always the same int with default xoroshiro's prng and default seed")
    (is (= 0.2594879491552782
           (-> (sut/prng {})
               (sut/as-double 0.0 10.0)))
        "Returns always the same double with default xoroshiro's prng and default seed"))
  (testing "Three times"
    (is (= [6 7 67]
           ((juxt #(sut/as-int % 0 10) #(sut/as-int % 6 12) #(sut/as-int % 60 72)) (sut/prng {})))
        "Returns the same sequence of integers")
    (is (= [0.2594879491552782 9.485617640334087 71.86763663280476]
           ((juxt #(sut/as-double % 0 10) #(sut/as-double % 6 12) #(sut/as-double % 60 72))
            (sut/prng {})))
        "Returns the same sequence of doubles")))

(deftest prng-pair
  (is (= [[56 59] [99.00727474603568 44.32935272914683]]
         (let [prng* (-> {}
                         sut/prng)]
           (vector (sut/as-int-pair prng* 10 100) (sut/as-double-pair prng* 10.0 100.0))))
      "Return pairs")
  (is (every? #(and (double? %) (<= 10.0 % 100.0) (< % 100.0))
              (-> (sut/prng {})
                  (sut/as-double-pair 10.0 100.0)))
      "A double pair is made of doubles in `[min; max[`")
  (is (= [(sut/as-int-pair (sut/prng {}) 10 100) (sut/as-double-pair (sut/prng {}) 10.0 100.0)]
         [(sut/let-int-pair [i j] (sut/prng {}) 10 100 [i j])
          (sut/let-double-pair [x y] (sut/prng {}) 10.0 100.0 [x y])])
      "The pair bound by the macro is the one drawn as a pair")
  (is (= 2.0 (sut/let-double-pair [x y] (sut/prng {}) 1.0 1.0 (+ x y)))
      "The body reads the two values")
  (let [a nil
        prng (sut/prng {})]
    (is (nil? (sut/let-double-pair [x y] prng a 1.0 (+ x y))) "Nothing drawn without a bound")
    (is (= (sut/as-double (sut/prng {}) 0 1) (sut/as-double prng 0 1))
        "the generator has not advanced")))

(deftest prng-set
  (is (= [[56 59 89] [44.32935272914683 47.020137246995276 99.99216829772887]]
         (let [prng* (-> {}
                         sut/prng)]
           (vector (sut/as-ints prng* 3 10 100) (sut/as-doubles prng* 3 10.0 100.0))))
      "Returns set of values"))

(deftest reuse-seed
  (is (= [58 62.2842652755631 58 62.2842652755631]
         (let [prng* (-> #::opti{:prng-name :xoroshiro128
                                 :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}
                         sut/prng)
               prng2* (-> #::opti{:prng-name :xoroshiro128
                                  :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}
                          sut/prng)]
           (vector (sut/as-int prng* 10 100)
                   (sut/as-double prng* 10.0 100.0)
                   (sut/as-int prng2* 10 100)
                   (sut/as-double prng2* 10.0 100.0))))
      "With the same seed, the same results are found"))

(deftest from-seed
  (is (= [[58 62.2842652755631] [58 62.2842652755631]]
         (let [prng* (-> #::opti{:prng-name :xoroshiro128
                                 :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}
                         sut/prng)
               tmp (vector (sut/as-int prng* 10 100) (sut/as-double prng* 10.0 100.0))
               prng2* (sut/from-seed prng*)]
           (vector tmp (vector (sut/as-int prng2* 10 100) (sut/as-double prng2* 10.0 100.0)))))
      "With from-seed, the same results are found"))

(deftest uuid-seed
  (is (= [[58 62.2842652755631] [58 62.2842652755631]]
         (let [prng* (-> #::opti{:prng-name :xoroshiro128
                                 :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}
                         sut/prng)
               tmp (vector (sut/as-int prng* 10 100) (sut/as-double prng* 10.0 100.0))
               prng2* (-> #::opti{:prng-name :xoroshiro128
                                  :seed (sut/uuid-seed prng*)}
                          sut/prng)]
           (vector tmp (vector (sut/as-int prng2* 10 100) (sut/as-double prng2* 10.0 100.0)))))
      "Using the seed comes back at the beginning of the random sequence"))

(deftest reset
  (is (= [[58 62.2842652755631] [58 62.2842652755631]]
         (let [prng* (-> #::opti{:prng-name :xoroshiro128
                                 :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}
                         sut/prng)
               tmp (vector (sut/as-int prng* 10 100) (sut/as-double prng* 10.0 100.0))
               prng2* (sut/reset prng*)]
           (vector tmp (vector (sut/as-int prng2* 10 100) (sut/as-double prng2* 10.0 100.0)))))
      "Reset comes back to seed"))

(deftest copy-test
  (doseq [prng-name (keys (dissoc sut/prng-registry :built-in))]
    (let [p (sut/prng #::opti{:prng-name prng-name
                              :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"})
          _ (doall (sut/as-doubles p 7 0 1))
          c (sut/copy p)
          from-p (vec (sut/as-doubles p 5 0 1))]
      (is (= from-p (vec (sut/as-doubles c 5 0 1)))
          (str prng-name
               ": the copy draws the same values, the draws of the original not advancing it"))))
  (let [p (sut/prng #::opti{:stateless? true})]
    (is (identical? p (sut/copy p)) "A stateless one is a value, returned as is")))

(deftest change-prng
  (is (= 8
         (-> (sut/prng #::opti{:prng-name :xoroshiro128
                               :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"})
             (sut/as-int 0 10)))
      "Xoroshiro"))

(deftest valid-prng-test
  (is (nil? (sut/valid-prng {})) "Default parameters build a prng")
  (is (contains? (sut/valid-prng #::opti{:seed "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"}) :seed)
      "A string is not a seed, even parseable as a uuid")
  (is (= {:error :not-found
          :prng-name :unknown}
         (sut/valid-prng #::opti{:prng-name :unknown}))
      "An unknown name is reported")
  (is (contains? (sut/valid-prng #::opti{:seed "not-a-uuid"}) :seed) "An invalid seed is reported")
  (is (contains? (sut/valid-prng #::opti{:seed 12}) :seed) "A seed of the wrong type is reported"))

(deftest fastest-test
  (let [seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"
        draws (fn [prng-name]
                (let [p (sut/prng #::opti{:seed seed
                                          :prng-name prng-name})]
                  (vec (repeatedly 5 #(sut/as-double p 0 1)))))]
    (is (= (draws #?(:clj :xoroshiro128-jvm
                     :cljs :xoroshiro128-js))
           (draws :fastest))
        "The fastest generator of the platform, under one name for every platform")
    (is (nil? (sut/valid-prng #::opti{:prng-name :fastest})) "A valid name")))

(deftest stateless-prng-test
  (let [seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3d"
        stateless (sut/prng #::opti{:seed seed
                                    :stateless? true})
        [x next-prng] (sut/draw-double stateless 0 1)]
    (is (= [x x] [(first (sut/draw-double stateless 0 1)) (first (sut/draw-double stateless 0 1))])
        "A stateless generator is a value: drawing again from it gives the same double")
    (is (= [x (first (sut/draw-double next-prng 0 1))]
           (let [stateful (sut/prng #::opti{:seed seed})]
             [(sut/as-double stateful 0 1) (sut/as-double stateful 0 1)]))
        "Its successive draws are those of its version with a state")
    (is (some? (sut/prng #::opti{:stateless? true})) "With the default seed and name")
    (is (nil? (sut/valid-prng #::opti{:stateless? true}))
        "Default parameters build a stateless prng")
    (is (= {:error :not-found
            :prng-name :built-in
            :stateless? true}
           (sut/valid-prng #::opti{:prng-name :built-in
                                   :stateless? true}))
        "A generator without stateless version is reported")
    (is (nil? (sut/prng #::opti{:prng-name :built-in
                                :stateless? true}))
        "and builds nothing")))

(deftest prng-refused-test
  (is (nil? (sut/prng #::opti{:prng-name :unknown}))
      "An unknown name builds nothing, without exception")
  (is (nil? (sut/prng #::opti{:seed "not-a-uuid"}))
      "An invalid seed builds nothing, without exception")
  (is (nil? (sut/prng #::opti{:seed 12}))
      "A seed of the wrong type builds nothing, without exception"))

(deftest null-seed-test
  (let [seed #uuid "00000000-0000-0000-0000-000000000000"]
    (doseq [prng-name [:xoroshiro128 :fastest]]
      (let [prng (sut/prng #::opti{:prng-name prng-name
                                   :seed seed})]
        (is (= seed (sut/uuid-seed prng)))
        (is (every? pos? (sut/as-doubles prng 5 0 1))
            "The null uuid draws something else than 0")))))
