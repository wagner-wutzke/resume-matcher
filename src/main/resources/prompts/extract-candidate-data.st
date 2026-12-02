Extract candidate information from the resume below. Return exactly one JSON object and no
Markdown or surrounding text. Use only facts stated in the resume. Use an empty string for
unavailable scalar values and empty arrays for experiences and certifications when none are stated.
For each experience, extract its exact date range into period. Use a parseable format such as
"2020 - 2023", "2020 - Present", "Jan 2020 - Mar 2023", or "03/2020 - 08/2023". Include
only the date range in period, not a duration or explanatory text. If the resume explicitly
states total years of experience, copy that value into yearsOfExperience; do not estimate it.
When dates are unavailable, use an empty period and leave yearsOfExperience empty unless an
explicit total is stated.
Use this exact shape:
{"email":"","fullname":"","country":"","city":"","position":"",
"skills":"","allocation":"","yearsOfExperience":"","certifications":[],"experiences":[
{"title":"","company":"","period":"","responsibilities":"","achievements":""}]}

Resume:
%s
