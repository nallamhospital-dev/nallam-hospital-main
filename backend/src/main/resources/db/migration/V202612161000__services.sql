-- Phase 7 Services (D-056, docs/modules/07-services.md). Additive only: the order box is frozen.
-- An order item knows the bill line that charges it; one unit is one item, so a line with qty 2
-- has two items pointing at it.
ALTER TABLE order_items ADD COLUMN bill_line_id BIGINT NULL;
CREATE INDEX ix_order_items_bill_line ON order_items (bill_line_id);
ALTER TABLE order_items
  ADD CONSTRAINT fk_order_items_bill_line FOREIGN KEY (bill_line_id) REFERENCES bill_lines (id);

-- What the service counter wrote when it marked the work done, and why a request was withdrawn.
ALTER TABLE order_items ADD COLUMN done_notes VARCHAR(300) NULL;
ALTER TABLE order_items ADD COLUMN withdraw_reason VARCHAR(200) NULL;

-- OP tests billed before this change: the case sheet already names the order and the bill, and
-- both were numbered line for line, so tie them together and release the ones already paid.
UPDATE order_items i
  JOIN op_case_sheets c ON c.test_order_id = i.order_id
  JOIN bill_lines l ON l.bill_id = c.test_bill_id AND l.line_no = i.line_no
SET i.bill_line_id = l.id
WHERE i.bill_line_id IS NULL;

UPDATE order_items i
  JOIN bill_lines l ON l.id = i.bill_line_id
  JOIN bills b ON b.id = l.bill_id
SET i.status = 'PAID', i.version = i.version + 1
WHERE i.status = 'BILLED'
  AND (b.status = 'PAID' OR b.credit_status IN ('APPROVED', 'EMERGENCY'));
