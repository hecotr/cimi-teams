alter table wb_library_revision drop constraint wb_library_revision_kind_check;
alter table wb_library_revision add constraint wb_library_revision_kind_check
    check (kind in ('FILE', 'RESOURCE', 'GOAL', 'MEMORY'));
