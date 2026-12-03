INSERT INTO queues (name, queue_type, priority, max_depth_threshold, is_relaxable, required_skills, allowed_agent_geographies)
SELECT name, queue_type, priority, threshold, relaxable, skills::TEXT[],
       CASE WHEN us_only THEN ARRAY['US_CENTRAL', 'US_EAST', 'US_WEST']
            ELSE ARRAY['US_CENTRAL', 'US_EAST', 'US_WEST', 'LATAM_NEARSHORE', 'APAC_OPS'] END
FROM (VALUES
    ('FRAUD_SPECIALIST_QUEUE',     'FRAUD',      10,  20,  FALSE, '{FRAUD_INVESTIGATION}',                TRUE),
    ('FUNDING_CLEAN_QUEUE',        'STANDARD',   20,  50,  FALSE, '{CLEAN_FUNDING}',                      TRUE),
    ('OUTBOUND_CALL_QUEUE',        'SPECIALIST', 30,  30,  FALSE, '{OUTBOUND_CALL}',                      TRUE),
    ('ID_VERIFICATION_QUEUE',      'SPECIALIST', 40,  30,  FALSE, '{ID_VERIFICATION}',                    FALSE),
    ('GAP_VERIFICATION_QUEUE',     'SPECIALIST', 50,  40,  FALSE, '{GAP_STIP}',                           FALSE),
    ('PROOF_OF_INCOME_QUEUE',      'SPECIALIST', 60,  40,  TRUE,  '{PROOF_OF_INCOME}',                    FALSE),
    ('PROOF_OF_RESIDENCE_QUEUE',   'SPECIALIST', 70,  25,  TRUE,  '{PROOF_OF_RESIDENCE}',                 FALSE),
    ('GENERAL_STIPULATIONS_QUEUE', 'GENERALIST', 80,  100, FALSE, '{PROOF_OF_INCOME,PROOF_OF_RESIDENCE}', FALSE),
    ('APPROVED_TX_QUEUE',          'STANDARD',   90,  20,  FALSE, '{}',                                   TRUE),
    ('APPROVED_CA_QUEUE',          'STANDARD',   90,  20,  FALSE, '{}',                                   TRUE),
    ('APPROVED_NY_QUEUE',          'STANDARD',   90,  20,  FALSE, '{}',                                   TRUE),
    ('APPROVED_FL_QUEUE',          'STANDARD',   90,  20,  FALSE, '{}',                                   TRUE),
    ('APPROVED_QUEUE',             'STANDARD',   100, 40,  FALSE, '{}',                                   TRUE),
    ('UNFUNDED_DISPOSITION_QUEUE', 'UNFUNDED',   110, 20,  FALSE, '{}',                                   TRUE),
    ('DEFAULT_EXCEPTION_QUEUE',    'EXCEPTION',  120, 10,  FALSE, '{}',                                   TRUE)
) AS q (name, queue_type, priority, threshold, relaxable, skills, us_only);

-- One rule per line: DefaultRulesTest reads these rows directly.
INSERT INTO routing_rules (evaluation_order, name, is_protected, queue_id, krules_definition)
SELECT r.evaluation_order, r.name, r.is_protected, q.id, r.definition::JSONB
FROM (VALUES
    (10, 'Funded is terminal', TRUE, NULL, '{"field":"appStatus","op":"EQ","value":"FUNDED"}'),
    (20, 'Fraud review or alert', TRUE, 'FRAUD_SPECIALIST_QUEUE', '{"any":[{"field":"appStatus","op":"EQ","value":"FRAUD_REVIEW"},{"field":"openTasks","op":"CONTAINS","value":"FRAUD_ALERT"}]}'),
    (30, 'Unfunded', FALSE, 'UNFUNDED_DISPOSITION_QUEUE', '{"field":"appStatus","op":"EQ","value":"UNFUNDED"}'),
    (40, 'In review: proof of income', FALSE, 'PROOF_OF_INCOME_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"IN_REVIEW"},{"field":"openTasks","op":"CONTAINS","value":"PROOF_OF_INCOME"}]}'),
    (50, 'In review: proof of residence', FALSE, 'PROOF_OF_RESIDENCE_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"IN_REVIEW"},{"field":"openTasks","op":"CONTAINS","value":"PROOF_OF_RESIDENCE"}]}'),
    (60, 'Funding: GAP', FALSE, 'GAP_VERIFICATION_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},{"field":"openTasks","op":"CONTAINS","value":"GAP_STIP"}]}'),
    (70, 'Funding: income', FALSE, 'PROOF_OF_INCOME_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},{"field":"openTasks","op":"CONTAINS","value":"INCOME_STIP"}]}'),
    (80, 'Funding: ID verification', FALSE, 'ID_VERIFICATION_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},{"field":"openTasks","op":"CONTAINS","value":"ID_VERIFICATION_STIP"}]}'),
    (90, 'Funding: outbound call', FALSE, 'OUTBOUND_CALL_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},{"field":"openTasks","op":"CONTAINS","value":"OUTBOUND_CALL_STIP"}]}'),
    (100, 'Funding: no open tasks', FALSE, 'FUNDING_CLEAN_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},{"field":"openTasks","op":"IS_EMPTY"}]}'),
    (110, 'Approved: TX', FALSE, 'APPROVED_TX_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"APPROVED"},{"field":"state","op":"EQ","value":"TX"}]}'),
    (120, 'Approved: CA', FALSE, 'APPROVED_CA_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"APPROVED"},{"field":"state","op":"EQ","value":"CA"}]}'),
    (130, 'Approved: NY', FALSE, 'APPROVED_NY_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"APPROVED"},{"field":"state","op":"EQ","value":"NY"}]}'),
    (140, 'Approved: FL', FALSE, 'APPROVED_FL_QUEUE', '{"all":[{"field":"appStatus","op":"EQ","value":"APPROVED"},{"field":"state","op":"EQ","value":"FL"}]}'),
    (150, 'Approved: other states', FALSE, 'APPROVED_QUEUE', '{"field":"appStatus","op":"EQ","value":"APPROVED"}')
) AS r (evaluation_order, name, is_protected, queue_name, definition)
LEFT JOIN queues q ON q.name = r.queue_name;
