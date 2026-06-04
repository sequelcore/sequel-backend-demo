insert into sequel_blocks (id, name, active)
values (1, 'Mortar', true)
on conflict (id) do update
set name = excluded.name,
    active = excluded.active;

insert into sequel_blocks (id, name, active)
values (2, 'Vigil', false)
on conflict (id) do update
set name = excluded.name,
    active = excluded.active;
