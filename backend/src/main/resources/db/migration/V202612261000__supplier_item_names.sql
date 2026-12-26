-- What each supplier calls our items on its bills (K09 §3, "remembered name"). A name the store
-- matched once by hand matches by itself on that supplier's next bill.
CREATE TABLE supplier_item_names (
  supplier_id  BIGINT       NOT NULL,
  name_key     VARCHAR(160) NOT NULL,
  item_id      BIGINT       NOT NULL,
  updated_at   DATETIME(3)  NOT NULL,
  updated_by   BIGINT       NOT NULL,
  CONSTRAINT pk_supplier_item_names PRIMARY KEY (supplier_id, name_key),
  CONSTRAINT fk_supplier_item_names_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
  CONSTRAINT fk_supplier_item_names_item FOREIGN KEY (item_id) REFERENCES items (id),
  CONSTRAINT fk_supplier_item_names_user FOREIGN KEY (updated_by) REFERENCES users (id)
);
