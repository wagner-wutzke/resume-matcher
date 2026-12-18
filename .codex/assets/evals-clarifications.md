# Resume Matcher Evals Question

> I developed an AI Agent which scores and ranks available job candidates against open job
> positions.
> The ranking approach evaluates each candidate against four independent criteria: required skills,
> years of experience, professional experience, and certifications. Each criterion gets an integer
> raw score from 0 to 5, plus an evidence citation. Effective weights are percentages that sum to
> 100.

> For each criterion, the prompt defines the weighted score as (rawScore / 5) * weight, rounded to
> one
> decimal using half-up rounding. The weighted total is the sum of the rounded criterion scores.
> The weighted total is the sum of the four rounded criterion scores.
>
> How could I create and implement the best and most meaningful evals for this agent, in order to
> prove it is finding the most suitable candidates for each open position?

There’s already a substantial evaluation harness and golden set in the repository. I’m reading
its data schema, metrics, and ranking prompt now; that should let me distinguish what you already
measure from the gaps that matter for “best suitable candidate.”

The repo already covers retrieval recall, ranking nDCG, score error, and explanation relevance. Two
important caveats surfaced: the current grade conversion compresses a 0–100 relevance score into a
very narrow nDCG gain range, and the score MAE compares recruiter relevance against a rubric
percentage as if they were the same scale. I’m checking the fixture and report implementation for
more precise recommendations.

Your repo already has the core of a useful eval system: a recruiter-labeled golden set, candidate
fixtures, an isolated Qdrant evaluation collection, and separate retrieval, ranking, and explanation
stages. The key is to treat “best suitable” as several claims to verify, rather than relying on one
aggregate score.

## Evals to prioritize

| Question                                 | Useful measures                                                                                           |
|------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| Did retrieval find suitable candidates?  | Recall@K for strong/good matches; also report relevant candidates missed                                  |
| Are the best candidates near the top?    | nDCG@K with graded relevance labels; Precision@K or Success@K for shortlist quality                       |
| Are scores and rubric judgments correct? | Exact score arithmetic checks, per criterion raw-score agreement, and recruiter review of disagreements   |
| Is the evidence sound?                   | Citation support rate, citation relevance, and unsupported-claim rate                                     |
| Does the whole flow work?                | End-to-end top-K quality and coverage, including candidates lost during retrieval or candidate resolution |

I’d make end-to-end ranking quality the headline result, with retrieval and rubric diagnostics
alongside it. A good ranker cannot recover a candidate that Qdrant never retrieves.

## Fix two metric interpretation issues

The current nDCG implementation uses a custom gain based on `2^(relevanceScore / 100) - 1`. That
makes the gains for labels such as 62 and 83 fairly close together, so it may understate ranking
mistakes. A more interpretable choice is to map recruiter labels to explicit ordinal grades—such as
no match = 0, low = 1, good = 2, strong = 3—and calculate standard nDCG from those grades. Keep the
original 0–100 labels for analysis if useful.

The current score MAE compares the model’s rubric percentage with recruiter `relevanceScore`. Those
values may not measure the same thing: one is the weighted rubric result; the other is an overall
relevance judgment. Treat MAE as meaningful only if raters are explicitly instructed to score the
same rubric and scale. Otherwise, use recruiter labels for ranking metrics and evaluate rubric
scores against criterion-level judgments.

## Build a stronger, reviewable gold set

Your current cases provide overall relevance scores for a small set of expected candidates. To
assess the rubric itself, add judgments per job and candidate:

- A raw score from 0–5 for each of the four criteria.
- A short rationale tied to the supplied structured candidate data.
- Evidence quotes or field references supporting each criterion.
- Whether the candidate is a strong, acceptable, weak, or unsuitable fit.

Have two reviewers label a sample independently, then resolve disagreements. Include hard negatives
and near-matches, not only obvious good candidates. Make sure every candidate in the ranking pool is
judged, or clearly mark unjudged candidates so ranking metrics do not silently treat them as
irrelevant.

Separate data used to tune prompts and weights from a held-out set used for final evaluation.
Include different role families, seniority levels, and varying amounts of resume detail.

## Add deterministic and evidence checks

The weighted-score calculation is deterministic, so test every returned item automatically:

- Each raw score is an integer from 0 to 5.
- The four effective weights sum to 100 and match the request.
- Each weighted score equals `(rawScore / 5) * weight`, rounded half-up to one decimal.
- The total equals the sum of the four rounded criterion scores.
- Candidate IDs are unique and correspond to the input pool; no candidate is omitted.

Then evaluate whether each citation actually supports its score. Exact quote matching can catch
fabricated quotations; a reviewer or carefully validated evaluator can judge whether a field
reference is relevant. Track unsupported claims separately from explanation relevance. An
explanation can sound relevant while still misrepresenting the evidence.

## Run controlled comparisons

Use the existing evaluation profile to compare changes to the prompt, model, embedding setup,
retrieval K, chunk size, or weights. Record the model and prompt version, effective weights, dataset
version, and retrieval configuration with each report. Compare results by job case as well as in
aggregate, since macro averages can hide a bad role-specific regression.

The repository documents the evaluation command as `mvn -Pevaluation verify`. Its harness requires
model credentials and Qdrant, and writes JSON and HTML reports. I reviewed the code and fixture
structure but did not run the evaluation.

One limitation remains: even strong results on this dataset show performance on these labeled cases,
not proof that the system always finds the best candidate. Human review of representative errors and
ongoing evaluation on new, consented data are necessary to support that broader claim.

---

> You mentioned the following in your previous answer "Two important caveats surfaced: the current
> grade conversion compresses a 0–100 relevance score into a very narrow nDCG gain range, and the
> score MAE compares recruiter relevance against a rubric percentage as if they were the same scale.
> ". How would you
> solve this matter?

I’ll read the clarification file and inspect the current metric code and report labels, then propose
a concrete fix that keeps recruiter relevance judgments and rubric scores on their proper scales.

I’d fix the two issues separately: use **ordinal relevance grades for ranking metrics**, and stop
treating recruiter relevance as a numeric target for the rubric score.

### 1. Use explicit grades for nDCG

Your current labels already use four bands. Map them to ordered grades:

| Recruiter relevance score | Label        | nDCG grade |
|--------------------------:|--------------|-----------:|
|                      0–50 | no match     |          0 |
|                     51–70 | low match    |          1 |
|                     71–85 | good match   |          2 |
|                    86–100 | strong match |          3 |

Then use standard gain `2^grade - 1` in DCG. That gives gains of 0, 1, 3, and 7, so putting a strong
match below a low match costs more than swapping two nearby scores within the same band.

In `EvaluationMetricCalculator`, keep the existing `relevanceScore` labels for retrieval recall, but
transform them for nDCG. The key change is effectively:

```java
private static int relevanceGrade(int score) {
  return switch (matchingLabel(score)) {
    case "no match" -> 0;
    case "low match" -> 1;
    case "good match" -> 2;
    case "strong match" -> 3;
    default -> throw new IllegalStateException();
  };
}

private static double discountedGain(List<Integer> grades) {
  double total = 0.0;
  for (int index = 0; index < grades.size(); index++) {
    double gain = Math.pow(2.0, grades.get(index)) - 1.0;
    total += gain / (Math.log(index + 2.0) / Math.log(2.0));
  }
  return total;
}
```

Convert the scores to grades before calculating actual and ideal DCG. Add metric tests showing that
ideal ordering yields 1.0 and that moving a strong match below a low match reduces nDCG more than
swapping candidates within the same band. Rename the report label to make the basis explicit, for
example **nDCG@5 (four relevance bands)**.

### 2. Separate ranking judgments from rubric score evaluation

Keep the recruiter’s 0–100 relevance score as a label for retrieval and ranking metrics. Remove or
relabel the existing MAE/RMSE comparison against that score: it measures disagreement between two
different constructs, not necessarily rubric accuracy.

To evaluate the rubric’s numeric score, extend the gold set with human judgments for each criterion,
using the same 0–5 scale and the same supplied evidence. Calculate the reference weighted total with
the same effective weights and half-up rounding as production. Then compare the model’s criterion
scores and weighted total against that reference using per-criterion exact-match rate or MAE, plus
weighted-total MAE. Keep recruiter relevance separate as the ranking label.

If criterion-level judgments are not available yet, I’d remove MAE/RMSE from the headline report and
show score bands or a reviewer disagreement analysis instead. An LLM evaluator can help triage
cases, but it should not be treated as the ground truth for numeric accuracy.

### 3. Keep evaluation coverage explicit

The current fixture labels only a handful of candidates per job. For ranking metrics, make sure the
pool being judged is sufficiently complete; otherwise an unjudged candidate in the pool can’t fairly
be considered irrelevant or absent from the ideal ordering. Record the judged pool size and report
coverage with nDCG, and keep retrieval recall’s denominator to candidates explicitly judged
relevant.

So the minimal implementation change is: **ordinal-grade nDCG; no recruiter-score MAE; add
criterion-level gold labels before reporting rubric accuracy**. I haven’t changed the files yet;
this is the recommended evaluation design.

---

> How could ranking match (strong, good, low, no match) accuracy be calculated for each find matches
> request?

To measure **match-band accuracy for each `find matches` request**, compare the agent’s band for
each returned candidate with a recruiter-assigned band for that candidate on the same job.

For example, if a recruiter labels 10 candidates and the agent assigns the exact band to 7,
exact-match accuracy is `7 / 10 = 70%`. You can also show a four-by-four confusion matrix to reveal
which bands are confused—for example, how often recruiter-labeled `strong match` candidates are
ranked as `good match`.

The current evaluation data can’t support this calculation: it labels candidates independently with
recruiter bands, but `find matches` derives bands from the agent’s weighted rubric score, and
ranking order doesn’t supply a separate predicted band for every labeled candidate. You’d need
paired recruiter and agent band labels per job-candidate pair. Also decide how to handle candidates
not returned—exclude them from band accuracy, or count them as `no match`; those choices answer
different questions.

For ranking quality, nDCG@5 already checks whether stronger recruiter-labeled candidates appear
nearer the top. It is complementary to band accuracy, which checks whether each band itself matches
the recruiter’s label.

---

## Match-Band Accuracy

> To measure match-band accuracy for each find matches request, compare the agent’s band for each
> returned candidate with a recruiter-assigned band for that candidate on the same job.
> For example, if a recruiter labels 10 candidates and the agent assigns the exact band to 7,
> exact-match accuracy is 7 / 10 = 70%. You can also show a four-by-four confusion matrix to reveal
> which bands are confused—for example, how often recruiter-labeled strong match candidates are
> ranked
> as good match."
> Please provide me with a plan and a design. Don't implement it.

I’ll inspect the current evaluation requirements and report model so the plan and design fit the
existing harness, especially its recruiter bands, per-case reports, and privacy rules. I’ll only
prepare the design; I won’t change implementation files.

## Plan

The per-request metric should compare the **band the agent actually returns** with the
recruiter-assigned band for the same job and candidate. The existing golden set already contains
recruiter `relevanceBand` labels; the missing piece is reporting a direct comparison against each
returned candidate’s band.

1. **Use one band classifier.** The UI currently derives bands from `weightedTotalScore`
   in [app.js](/home/wagner/Documents/work/resume-matcher/src/main/resources/static/app.js:493). The
   evaluation code has a separate score-to-band conversion. Consolidate the thresholds so the UI,
   response, and evaluation agree exactly, including for fractional weighted totals.
2. **Calculate accuracy on labeled returned candidates.** For each evaluation case, join returned
   candidates to recruiter labels. Count exact band matches over the candidates with both labels.
3. **Report coverage and missing labels separately.** Show how many recruiter-labeled candidates
   were returned, how many were not returned, and how many returned candidates had no recruiter
   label. Don’t treat “not returned” as an agent-assigned `no match`.
4. **Add per-case and aggregate report data.** Include exact accuracy and a 4×4 confusion matrix per
   case. Show a macro average across cases so large cases don’t dominate. Include per-band
   precision, recall, and F1 as diagnostics, with absent classes marked N/A.
5. **Test the comparisons and report behavior.** Cover every band pair, fractional scores at
   thresholds, missing labels, candidates not returned, empty results, ranking failures,
   aggregation, privacy, and JSON/HTML parity.

### Design

#### Band prediction

Add a shared production classifier that maps the weighted total to the UI’s four bands:

- `no match`: below 51
- `low match`: 51 through below 71
- `good match`: 71 through below 86
- `strong match`: 86 and above

Apply these thresholds directly to the weighted total; don’t round it to an integer first. Add the
resulting `matchBand` to
each [CandidateMatchItemResponse](/home/wagner/Documents/work/resume-matcher/src/main/java/net/wowdev/ai/resume/matcher/dto/CandidateMatchItemResponse.java),
and have the UI display that field. The evaluation should use the same classifier, avoiding
disagreement between the displayed band and the measured band.

#### Per-request calculation

For each case, pair the agent’s returned band with the recruiter’s `relevanceBand` using the job and
candidate join key. Calculate:

`exact band accuracy = exact matches / returned candidates with recruiter labels`

Example: 10 returned candidates have recruiter labels, and 7 bands agree exactly. Accuracy is
`7 / 10 = 70%`.

Also report **label coverage**: if the case has 15 recruiter-labeled candidates and 10 were returned
with labels, coverage is `10 / 15 = 66.7%`; the other 5 are reported as not returned. Any returned
candidates without gold labels are counted as unjudged and excluded from the accuracy denominator.

#### Confusion matrix and diagnostics

Rows represent recruiter bands; columns represent agent bands. For example:

| Recruiter \ Agent | No match | Low match | Good match | Strong match |
|-------------------|---------:|----------:|-----------:|-------------:|
| No match          |        1 |         1 |          0 |            0 |
| Low match         |        0 |         2 |          1 |            0 |
| Good match        |        0 |         0 |          2 |            1 |
| Strong match      |        0 |         0 |          0 |            2 |

This example has 7 exact matches out of 10 labeled returned candidates. The matrix shows which bands
were confused, while the separate coverage measure shows how many labeled candidates the request
returned.

#### Report and aggregation

Add a distinct **Match Band Accuracy** result per case, with accuracy, correct count,
labeled-returned count, unjudged-returned count, not-returned count, coverage, confusion matrix, and
per-band metrics. Keep these fields separate from nDCG and the descriptive rubric band counts.
Aggregate per-case accuracy with a macro average, and retain per-case values so the aggregate
doesn’t hide a weak request.

Accuracy is N/A when no returned candidates have recruiter labels, or when ranking fails. These
cases should remain distinguishable from a valid accuracy of zero.

#### Scope and data requirements

This measures the evaluation requests represented in the golden set; it does not create an accuracy
score for ordinary production requests that lack recruiter labels. Accuracy claims require recruiter
labels paired with candidates for each evaluated job. The reports should use the existing opaque
candidate aliases and omit candidate emails.

This design fits the
existing [recruiter-band schema](/home/wagner/Documents/work/resume-matcher/src/test/resources/evals/recruiter-golden-set.json), 
[ranking runner](/home/wagner/Documents/work/resume-matcher/src/test/java/net/wowdev/ai/resume/matcher/evals/RankingEvaluationRunner.java),
and report model. 

## Implementation Record

The approved design is implemented in the evaluation harness. One production `MatchBand` classifier
is used by the match response, UI label/color rendering, and evaluation. Ranking/all evaluation
reports now include per-case exact band accuracy, labeled-candidate coverage, unjudged and
not-returned counts, a recruiter-row/agent-column confusion matrix, per-band precision/recall/F1,
and macro-average accuracy. Explanation-only reports omit ranking accuracy. Ordinary matching
requests do not claim accuracy because they do not carry recruiter labels.
