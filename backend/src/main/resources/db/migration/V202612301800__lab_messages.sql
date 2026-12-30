-- Phase 7 Lab Part 3, slice L3b (docs/modules/07-lab-part2.md §7): messages opened in WhatsApp by
-- staff (click to send) and their texts. Append-only log (LR-15).
CREATE TABLE lab_deliveries (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  lab_visit_id BIGINT       NOT NULL,
  channel      VARCHAR(10)  NOT NULL,
  kind         VARCHAR(10)  NOT NULL,
  to_name      VARCHAR(120) NOT NULL,
  recipient    VARCHAR(15)  NOT NULL,
  status       VARCHAR(16)  NOT NULL,
  sent_at      DATETIME(3)  NOT NULL,
  sent_by      BIGINT       NOT NULL,
  CONSTRAINT pk_lab_deliveries PRIMARY KEY (id),
  CONSTRAINT fk_lab_deliveries_visit FOREIGN KEY (lab_visit_id) REFERENCES lab_visits (id),
  CONSTRAINT ck_lab_deliveries_channel CHECK (channel IN ('WHATSAPP')),
  CONSTRAINT ck_lab_deliveries_kind CHECK (kind IN ('READY', 'AMENDED', 'DOCTOR', 'RECOLLECT')),
  CONSTRAINT ck_lab_deliveries_status CHECK (status IN ('SENT_VIA_LINK'))
);
CREATE INDEX ix_lab_deliveries_visit ON lab_deliveries (lab_visit_id, id);

INSERT INTO settings (setting_key, module, value) VALUES
  ('lab.msgReady', 'lab', JSON_QUOTE('Dear {name}, your lab report (SID {sid}) from {hospital} is ready. Tests: {tests}. Please show this SID at the lab counter to collect the printed copy within {days} days. {phone}')),
  ('lab.msgAmended', 'lab', JSON_QUOTE('Dear {name}, your lab report (SID {sid}) from {hospital} has been corrected. Please do not use the earlier copy. Collect the new one at the lab counter within {days} days. {phone}')),
  ('lab.msgDoctor', 'lab', JSON_QUOTE('Dear {doctor}, the lab report of your patient {name} (SID {sid}) at {hospital} is ready. Tests: {tests}. {phone}')),
    ('lab.msgDoctorAmended', 'lab', JSON_QUOTE('Dear {doctor}, the lab report of your patient {name} (SID {sid}) at {hospital} has been corrected. Please do not use the earlier copy. Tests: {tests}. {phone}')),
  ('lab.msgRecollect', 'lab', JSON_QUOTE('Dear {name}, your sample for {tests} (SID {sid}) could not be processed at {hospital}. Please visit the lab again for a new sample. We regret the inconvenience. {phone}'));
