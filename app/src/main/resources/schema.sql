create table if not exists sequel_blocks (
    id bigint primary key,
    name text not null,
    active boolean not null
);
