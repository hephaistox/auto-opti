(ns auto-opti.guides-test
  "The Clojure examples of the guides, `docs/codox/*.md`, run and give the result written after `=>` (socle:REQ-LIV-009).
  Those of `docs/examples/*.org` are run by `bb examples`."
  (:require
   [clojure.java.io :as io]
   [clojure.string  :as str]
   [clojure.test    :refer [deftest is testing]]))

(defn- code-blocks
  "The Clojure blocks of a guide: the number of their first line and their code."
  [content]
  (->> (str/split-lines content)
       (map-indexed (fn [i line] [(inc i) line]))
       (reduce (fn [{:keys [block]
                     :as acc}
                    [n line]]
                 (cond
                   (and (nil? block) (= "```clojure" (str/trim line))) (assoc acc
                                                                              :block
                                                                              {:line n
                                                                               :code []})
                   (nil? block) acc
                   (= "```" (str/trim line))
                   (-> acc
                       (update :blocks conj (update block :code (partial str/join "\n")))
                       (dissoc :block))
                   :else (update-in acc [:block :code] conj line)))
               {:blocks []})
       :blocks))

(defn- expected-result
  "The text written after `;; =>` at the end of a block, `nil` when it gives none."
  [code]
  (second (re-find #"(?m)^\s*;+\s*=+>\s*(.+)$" code)))

(defn- run-block
  "The value of the last form of `code`, evaluated in a namespace of its own."
  [code]
  (let [ns-name* (gensym "auto-opti.guide-")]
    (binding [*ns* (create-ns ns-name*)]
      (try (refer-clojure) (load-string code) (finally (remove-ns ns-name*))))))

(defn- as-written?
  [expected actual]
  (let [expected (read-string expected)]
    (or (= expected actual) (= (pr-str expected) (pr-str actual)))))

(def ^:private guides
  (->> (.listFiles (io/file "docs/codox"))
       (filter #(str/ends-with? (.getName ^java.io.File %) ".md"))
       (sort-by #(.getName ^java.io.File %))))

(deftest code-blocks-test
  (is (= [{:line 2
           :code "(+ 1 2)\n;; => 3"}]
         (code-blocks "text\n```clojure\n(+ 1 2)\n;; => 3\n```\n```shell\nls\n```")))
  (is (= "3" (expected-result "(+ 1 2)\n;; ==> 3")))
  (is (nil? (expected-result "(+ 1 2)")))
  (is (not (as-written? "4" (run-block "(+ 1 2)")))))

(deftest guides-examples-test
  (is (seq (mapcat (comp code-blocks slurp) guides)) "The guides have examples")
  (doseq [guide guides
          {:keys [line code]} (code-blocks (slurp guide))]
    (testing (str (.getPath ^java.io.File guide) ":" line)
      (let [actual (try (run-block code) (catch Throwable e e))
            expected (expected-result code)]
        (is (not (instance? Throwable actual)) "The example runs")
        (when expected
          (is (as-written? expected actual)
              (str "written: " expected "\n  given: " (pr-str actual))))))))
