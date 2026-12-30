(ns auto-opti.eval-test
  (:require
   [auto-core.schema :as core-schema]
   [auto-opti        :as-alias opti]
   [auto-opti.eval   :as sut]
   [auto-opti.prng   :as opt-prng]
   [auto-opti.seed   :as opt-seed]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(deftest registry-schema-test
  (is (nil? (core-schema/validate-humanize sut/registry-schema))
      "The registry-schema itself is a well-formed malli schema.")
  (testing "Names are keywords as declared by `id`."
    (is (= :keyword sut/id))
    (is (every? keyword? (keys sut/registry))))
  (is (nil? (core-schema/validate-data-humanize sut/registry-schema sut/registry))
      "The registry validates against its own closed, `::opti`-qualified schema."))

(deftest registry-content-test
  (testing "The built-in montecarlo-pi evaluation is registered with the expected entries."
    (let [entry (:montecarlo-pi sut/registry)]
      (is (some? entry) "montecarlo-pi is registered")
      (is (string? (::opti/doc entry)))
      (is (keyword? (::opti/rep-type entry)))
      (is (keyword? (::opti/sol-type entry)))
      (is (fn? (::opti/valid-pars entry)))
      (is (fn? (::opti/eval-fn entry))))))

(deftest registry-dispatch-test
  (testing "`:valid-pars` looked up through the registry validates the model."
    (let [valid-pars (-> sut/registry
                         :montecarlo-pi
                         ::opti/valid-pars)]
      (is (nil? (valid-pars {}
                            nil
                            {:radius 10
                             :iterations 1}))
          "Valid model returns nil")
      (is (some? (valid-pars {}
                             nil
                             {:radius "r"
                              :iterations "i"}))
          "Invalid model returns errors")))
  (testing "`:eval` looked up through the registry runs the evaluation."
    (let [eval-fn (-> sut/registry
                      :montecarlo-pi
                      ::opti/eval-fn)
          pi (eval-fn {}
                      nil
                      {:radius 100
                       :iterations 100000}
                      nil
                      {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fe"})]
      (is (number? pi))
      (is (< 3.0 pi 3.3) "Montecarlo approximation is close to π"))))

(deftest valid-eval-test
  (is (nil? (sut/valid-eval :montecarlo-pi
                            nil
                            nil
                            {:radius 100
                             :iterations 100}))
      "A valid evaluation")
  (is (= {:error :not-found
          :kw :non-existing}
         (sut/valid-eval :non-existing {} nil {:radius 100}))
      "An unknown name is reported")
  (is (contains? (sut/valid-eval :montecarlo-pi
                                 nil
                                 nil
                                 {:radius "r"
                                  :iterations 100})
                 :model)
      "Refused parameters are reported, field by field"))

(deftest eval-map-test
  (is (nil?
       (sut/eval-map :non-existing {} nil {:seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fe"}))
      "An unknown evaluation builds nothing")
  (is (nil? (sut/eval-map :montecarlo-pi
                          nil
                          nil
                          {:radius "r"
                           :iterations 100}))
      "Refused parameters build nothing")
  (is
   (nil? (sut/eval-map :montecarlo-pi
                       nil
                       nil
                       {:radius 100
                        :iterations nil}))
   "Neither does a missing number of iterations: the model is checked before the evaluation, not by it")
  (is (let [eval-fn (sut/eval-map :montecarlo-pi
                                  nil
                                  nil
                                  {:radius 100
                                   :iterations 100})]
        (eval-fn nil {::opti/seed #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fe"}))
      "A valid evaluation"))

(def ^:private root #uuid "6db832f7-c10a-414a-b08b-eb5ef1d9b4fe")

(def ^:private stock-registry
  "The stock is the representation: is it enough for the demands of the days, drawn at random?"
  (let [entry (fn [rep-type sol-type eval-fn]
                #::opti{:doc "Example"
                        :rep-type rep-type
                        :sol-type sol-type
                        :valid-pars (fn [_params _iterator-fn model]
                                      (when-not (map? model) {:model :not-a-map}))
                        :eval-fn eval-fn})
        draws (fn [n seed]
                (let [prng (opt-prng/prng {::opti/seed seed})]
                  (vec (repeatedly n #(opt-prng/as-int prng 0 100)))))]
    {:selling (entry :stock
                     :sales
                     (fn [_params _iterator-fn {:keys [nb-days]} stock {::opti/keys [seed]}]
                       (when stock
                         {:stock stock
                          :demands (draws nb-days seed)})))
     :costing
     (entry
      :sales
      :cost
      (fn [_params _iterator-fn {:keys [unit-cost]} {:keys [stock demands]} {::opti/keys [seed]}]
        {:left (* unit-cost (- stock (reduce + demands)))
         :noise (draws 3 seed)}))}))

(def ^:private selling
  #::opti{:eval-name :selling
          :model {:nb-days 5}})

(def ^:private costing
  #::opti{:eval-name :costing
          :model {:unit-cost 2}})

(deftest seed-test
  (let [evaluate (sut/eval-map :selling stock-registry nil nil {:nb-days 5})
        replication (fn [k] {::opti/seed (opt-seed/at-address root [:evaluation k])})]
    (is (= (evaluate 300 (replication 2)) (evaluate 300 (replication 2)))
        "The same representation and the same seed give the same solution")
    (is (= (:demands (evaluate 300 (replication 2))) (:demands (evaluate 500 (replication 2))))
        "Two representations are compared on the same draws")
    (is (not= (evaluate 300 (replication 2)) (evaluate 300 (replication 3)))
        "Another replication has other draws")))

(deftest valid-eval-chain-test
  (is (nil? (sut/valid-eval-chain stock-registry [selling costing])))
  (is (nil? (sut/valid-eval-chain stock-registry [selling])))
  (is (= {:error :no-step} (sut/valid-eval-chain stock-registry [])))
  (is (= {1 {:error :types-not-matching
             :sol-type :cost
             :rep-type :stock}}
         (sut/valid-eval-chain stock-registry [costing selling]))
      "The types which do not match are named")
  (is (= {0 {:model :not-a-map}
          1 {:error :not-found
             :kw :unknown}}
         (sut/valid-eval-chain stock-registry
                               [(dissoc selling ::opti/model) {::opti/eval-name :unknown}]))
      "Every refused step is told"))

(deftest context-test
  (let [registry {:seen #::opti{:doc "What it is given"
                                :rep-type :any
                                :sol-type :any
                                :valid-pars (constantly nil)
                                :eval-fn (fn [_params _iterator-fn _model rep context]
                                           (conj rep context))}}
        evaluate (sut/eval-map :seen registry nil nil nil)
        chain (sut/eval-chain registry [{::opti/eval-name :seen} {::opti/eval-name :seen}])]
    (is (= [[nil] [{:demand 1}]] [(evaluate []) (evaluate [] {:demand 1})])
        "A deterministic evaluation needs no context, another one is given it as it is")
    (is (= [nil nil] (chain [])) "No seed is made up in a chain")
    (is (= (mapv (fn [k]
                   {::opti/seed (opt-seed/child root k)
                    :demand 1})
                 [0 1])
           (chain []
                  {::opti/seed root
                   :demand 1}))
        "Each step of a chain has its own seed, and the rest of the context")))

(deftest eval-chain-test
  (let [context {::opti/seed root}
        evaluate (sut/eval-chain stock-registry [selling costing])
        sell (sut/eval-map :selling stock-registry nil nil {:nb-days 5})
        cost (sut/eval-map :costing stock-registry nil nil {:unit-cost 2})]
    (is (= (evaluate 300 context) (evaluate 300 context)))
    (is (= (cost (sell 300 {::opti/seed (opt-seed/child root 0)})
                 {::opti/seed (opt-seed/child root 1)})
           (evaluate 300 context))
        "Each step takes the solution of the one before, and has its own seed")
    (is (nil? (evaluate nil context)) "A step without solution ends the chain"))
  (let [noise #((sut/eval-chain stock-registry [(assoc selling ::opti/model {:nb-days %}) costing])
                 300
                 {::opti/seed root})]
    (is (= (:noise (noise 5)) (:noise (noise 50)))
        "The draws of a step do not depend on how many the one before makes"))
  (is (nil? (sut/eval-chain stock-registry [costing selling])) "A refused chain builds nothing"))
