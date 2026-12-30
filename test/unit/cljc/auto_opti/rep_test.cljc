(ns auto-opti.rep-test
  (:require
   [auto-core.schema :as core-schema]
   [auto-opti.rep    :as sut]
   #?(:clj [clojure.test :refer [deftest is testing]]
      :cljs [cljs.test :refer [deftest is testing] :include-macros true])))

(def a-uuid #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(deftest registry-schema-test
  (is (nil? (core-schema/validate-humanize sut/registry-schema))
      "The registry-schema is a well-formed malli schema.")
  (is (nil? (core-schema/validate-data-humanize sut/registry-schema sut/registry))
      "The registry validates against its own schema.")
  (is (every? keyword? (keys sut/registry)) "Rep-type names are keywords."))

(deftest valid-rep-test
  (testing "An evaluation with nothing to choose has no representation"
    (is (nil? (sut/valid-rep :none nil)))
    (is (contains? (sut/valid-rep :none {:seed a-uuid}) :rep) "errors are returned under :rep"))
  (testing "an unknown rep-type reports :not-found"
    (let [res (sut/valid-rep :does-not-exist nil)]
      (is (= :not-found (:error res)))
      (is (= :does-not-exist (:rep-type res)))))
  (testing "an explicit registry can be passed"
    (let [registry {:stock [:map [:stock :int]]}]
      (is (nil? (sut/valid-rep registry :stock {:stock 3})))
      (is (some? (sut/valid-rep registry :stock {})) "missing :stock")
      (is (some? (sut/valid-rep registry :stock {:stock "3"})) ":stock is a string"))))
