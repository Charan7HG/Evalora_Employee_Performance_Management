ALTER TABLE kpi_master
    ADD COLUMN job_category VARCHAR(40) NOT NULL DEFAULT 'OTHER',
    ADD CONSTRAINT ck_kpi_master_job_category
        CHECK (job_category IN (
            'SOFTWARE_DEVELOPER',
            'QA_TESTER',
            'DEVOPS_ENGINEER',
            'DATA_ANALYST',
            'UI_UX_DESIGNER',
            'OTHER'
        ));

ALTER TABLE employee_assignments
    ADD COLUMN job_category VARCHAR(40) NOT NULL DEFAULT 'OTHER',
    ADD CONSTRAINT ck_employee_assignment_job_category
        CHECK (job_category IN (
            'SOFTWARE_DEVELOPER',
            'QA_TESTER',
            'DEVOPS_ENGINEER',
            'DATA_ANALYST',
            'UI_UX_DESIGNER',
            'OTHER'
        ));
