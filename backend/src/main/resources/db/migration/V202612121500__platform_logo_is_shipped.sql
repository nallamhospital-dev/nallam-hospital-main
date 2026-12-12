-- The hospital logo ships with the application (assets in the repository, D-038); Settings no longer
-- takes an upload, so the setting that pointed at an uploaded file is removed. Files uploaded before
-- stay in `files` with their audit trail; nothing serves them any more.
DELETE FROM settings WHERE setting_key = 'hospital.logoFileId';
