## US-14 Reset a forgotten password

As a registered customer, I want to reset my password from the sign-in page, so that I can get back into my account without calling support.

Acceptance criteria
- AC1: Given I enter the email of my account, when I ask for a reset, then I receive an email with a reset link that expires after 30 minutes.
- AC2: Given I enter an email that has no account, when I ask for a reset, then I see the same confirmation message as for a known email, so nobody can learn which emails have accounts.
- AC3: The new password must be 8 to 64 characters long and contain at least one digit.
- AC4: A reset link works only once.
