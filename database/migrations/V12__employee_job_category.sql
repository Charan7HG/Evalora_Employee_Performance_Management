ALTER TABLE employees
    ADD COLUMN job_category VARCHAR(40),
    ADD CONSTRAINT ck_employees_job_category
        CHECK (job_category IN (
            'SOFTWARE_DEVELOPER',
            'QA_TESTER',
            'DEVOPS_ENGINEER',
            'DATA_ANALYST',
            'UI_UX_DESIGNER',
            'OTHER'
        ));
