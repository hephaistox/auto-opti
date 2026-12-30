(ns auto-opti.eval.montecarlo-test
  (:require
   [auto-opti                 :as-alias opti]
   [auto-opti.eval.montecarlo :as sut]
   [auto-opti.maths           :as opt-maths]
   #?(:clj [clojure.test :refer [deftest is]]
      :cljs [cljs.test :refer [deftest is] :include-macros true])))

(defn close-to-pi "Is `x` close to `π`?" [x] (<= (opt-maths/abs (- x opt-maths/PI)) 0.01))

(deftest eval-test
  (is (-> (sut/eval {}
                    nil
                    {:radius 100
                     :iterations 100000}
                    nil
                    {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fe"})
          close-to-pi)
      "Evaluation finds close to 3")
  (is (= {:nb-in 77
          :it 100
          :intermediate-criteria 3.08
          :iterations 100}
         (let [x (atom nil)]
           (sut/eval {}
                     (fn [iterator-params] (reset! x iterator-params))
                     {:radius 100
                      :iterations 100}
                     nil
                     {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fd"})
           @x))
      "iterator call")
  (is (= 3.08
         (sut/eval {}
                   nil
                   {:radius 100
                    :iterations 100}
                   nil
                   {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fd"}))
      "The estimate is 4 times the share of the drawn points in the circle, here 4 * 77 / 100")
  (let [estimate-of (fn [iterator-fn iterations]
                      (sut/eval {}
                                iterator-fn
                                {:radius 100
                                 :iterations iterations}
                                nil
                                {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fd"}))]
    (is (= (estimate-of nil 100) (estimate-of #(< (:it %) 100) 1000000))
        "Stopped by the iterator function, it returns the estimate so far")
    (is (= (estimate-of nil 100) (estimate-of (constantly nil) 100))
        "Only `false` stops it, not `nil`"))
  (is (nil? (sut/eval {}
                      nil
                      {:radius 100
                       :iterations 0}
                      nil
                      {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fd"}))
      "No draw, no estimate")
  (is (number? (sut/eval {}
                         nil
                         {:radius 1
                          :iterations 10}
                         nil
                         nil))
      "Without a seed, the default one, with a warning"))

(deftest valid-pars-test
  (is (= {:model {:error {:radius ["should be an integer"]
                          :iterations ["should be an integer"]}
                  :schema [:map [:radius :int] [:iterations :int]]
                  :data {:radius "r"
                         :iterations "i"}}}
         (sut/valid-pars {}
                         nil
                         {:radius "r"
                          :iterations "i"}))
      "Errors detected.")
  (is (nil? (sut/valid-pars {}
                            nil
                            {:radius 10
                             :iterations 1}))
      "Returns `nil` if valid."))
