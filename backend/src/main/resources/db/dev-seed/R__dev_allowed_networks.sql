-- Developer laptops only (dev profile): allow this computer and private LANs to sign in.
INSERT IGNORE INTO allowed_networks (cidr, label) VALUES
  ('127.0.0.0/8', 'This computer (dev)'),
  ('::1/128', 'This computer, IPv6 (dev)'),
  ('10.0.0.0/8', 'Private network (dev)'),
  ('172.16.0.0/12', 'Private network, Docker (dev)'),
  ('192.168.0.0/16', 'Private network (dev)');
