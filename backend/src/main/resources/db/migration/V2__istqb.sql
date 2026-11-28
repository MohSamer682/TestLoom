-- Risk = likelihood x impact (CTFL 5.2.1); priority stays as the computed risk level.
ALTER TABLE requirement ADD COLUMN likelihood VARCHAR(16) NOT NULL DEFAULT 'MEDIUM';
ALTER TABLE requirement ADD COLUMN impact VARCHAR(16) NOT NULL DEFAULT 'MEDIUM';

-- Test execution results feed the test completion report (CTFL 5.3.2).
ALTER TABLE test_case ADD COLUMN postconditions TEXT NOT NULL DEFAULT '';
ALTER TABLE test_case ADD COLUMN execution_status VARCHAR(16) NOT NULL DEFAULT 'NOT_RUN';
ALTER TABLE test_case ADD COLUMN actual_result TEXT NOT NULL DEFAULT '';
ALTER TABLE test_case ADD COLUMN executed_at TIMESTAMP WITH TIME ZONE;

-- Test levels and types the suite belongs to (CTFL 2.2).
ALTER TABLE test_suite ADD COLUMN test_level VARCHAR(32) NOT NULL DEFAULT 'SYSTEM';
ALTER TABLE test_suite ADD COLUMN test_type VARCHAR(32) NOT NULL DEFAULT 'FUNCTIONAL';

-- Review findings are resolved by the team (CTFL 3.2.2 follow-up); open high ones block exit.
ALTER TABLE finding ADD COLUMN resolved BOOLEAN NOT NULL DEFAULT FALSE;
