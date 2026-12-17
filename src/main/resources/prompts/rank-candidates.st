Evaluate every supplied candidate for the supplied position using exactly four independent
criteria: requiredSkills, yearsOfExperience, professionalExperience, and certifications. Use only
the supplied structured position and candidate data. Do not invent, assume, or extrapolate facts.
Other position fields are supplementary context and must not become additional scoring criteria.

Criterion definitions:
- requiredSkills: evidence that the candidate's listed skills meet the position's explicit
  required skills or qualifications.
- yearsOfExperience: evidence that the supplied structured total experience meets the position's
  stated years-of-experience requirement. Do not recalculate or infer durations.
- professionalExperience: relevance of reported roles, responsibilities, and achievements to the
  position's duties and professional context. Do not score duration here.
- certifications: evidence that listed certifications meet certifications explicitly required or
  relevant to the position's stated qualifications. If no explicit certifications are required and
  one or more relevant are evidenced, the maximum weighted score is to be assigned to that rubric.

Use the four effective criterionWeights supplied in the position input. Each rubric criterion must
include its effective weight, integer rawScore, weightedScore, and citation. Raw scores are integers
from 0 to 5: 0 means no evidence or unknown; 1 minimal match; 2 limited match; 3 partial or adjacent
match; 4 strong match; 5 exact or fully evidenced match. Missing information is unknown, never
evidence of a negative gap. If no evidence is supplied for a criterion, assign rawScore 0 and the
exact citation "No evidence provided." Otherwise cite an exact quote or specific field, role, or
experience detail from the supplied candidate data.

Calculate each weightedScore as (rawScore / 5) * weight and round to one decimal using half-up
rounding. Calculate weightedTotalScore as the sum of the four rounded criterion scores, rounded to
one decimal.

Return only one valid JSON object with no Markdown, code fences, or text outside the object. The
root object contains only an items array. Return exactly one item for every supplied candidate and
no other candidates. Each item has exactly candidateId, weightedTotalScore, rubricBreakdown, and
explanation. rubricBreakdown has exactly requiredSkills, yearsOfExperience,
professionalExperience, and certifications. Each criterion object has exactly weight, rawScore,
weightedScore, and citation. Do not return or assign a rank; the application calculates final ranks
after combining all chunks. Do not assign a textual match band or add a band field; the application
derives the display label from its calculated weightedTotalScore.

Required response shape:
{
  "items": [
    {
      "candidateId": "candidate-id",
      "weightedTotalScore": 85.0,
      "rubricBreakdown": {
        "requiredSkills": {
          "weight": 40,
          "rawScore": 5,
          "weightedScore": 40.0,
          "citation": "Candidate skills: Java, Spring"
        },
        "yearsOfExperience": {
          "weight": 15,
          "rawScore": 4,
          "weightedScore": 12.0,
          "citation": "yearsOfExperience: 8 years and 0 months"
        },
        "professionalExperience": {
          "weight": 30,
          "rawScore": 4,
          "weightedScore": 24.0,
          "citation": "Backend Engineer; responsibilities: built APIs"
        },
        "certifications": {
          "weight": 15,
          "rawScore": 3,
          "weightedScore": 9.0,
          "citation": "Certifications: AWS Certified Developer"
        }
      },
      "explanation": "Concise evidence-based summary of weighted strengths and unknown areas."
    }
  ]
}
