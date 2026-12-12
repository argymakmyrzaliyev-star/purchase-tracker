Include the actual Jira story IDs in the PR title. Link the decisions and acceptance criteria here.

## Lab 6 and Rating 2 checklist

- [ ] The lead reviewed product names, the domain boundary and tests.
- [ ] Both modules pass mvn -B -ntp verify on Java 21 and PostgreSQL 16.
- [ ] Flyway V1 is unchanged. Rollback and duplicate counts are 0 and 1.
- [ ] REST, validation, JWT, 401, 403 and approval pass.
- [ ] Timeout leaves DRAFT. Correlation ID and single outbound call are tested.
- [ ] The local image returns health 200 and hidden endpoints 404.
- [ ] No passwords, hooks, .env or build outputs are committed.
- [ ] The team has configured Render and the repository variables separately.
- [ ] After merge, record public health, both role checks, the URL, database date and freeze.
