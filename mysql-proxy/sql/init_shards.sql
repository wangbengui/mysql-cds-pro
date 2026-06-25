create database if not exists db_0000;
create database if not exists db_0001;

create table if not exists db_0000.orders_0000 (
  id bigint not null,
  user_id bigint not null,
  amount decimal(18,2) not null,
  create_time timestamp not null default current_timestamp,
  primary key(id),
  key idx_user_id(user_id)
) engine=InnoDB;

create table if not exists db_0000.orders_0001 like db_0000.orders_0000;
create table if not exists db_0001.orders_0000 like db_0000.orders_0000;
create table if not exists db_0001.orders_0001 like db_0000.orders_0000;

insert into mysql_cds.cds_table
  (logical_schema, logical_table, route_type, route_column, shard_count)
values
  ('app', 'orders', 'hash', 'id', 4)
on duplicate key update
  route_type = values(route_type),
  route_column = values(route_column),
  shard_count = values(shard_count),
  status = 'ACTIVE';

insert into mysql_cds.cds_shard
  (logical_schema, logical_table, shard_id, node_name, physical_schema, physical_table)
values
  ('app', 'orders', 0, 'node_0', 'db_0000', 'orders_0000'),
  ('app', 'orders', 1, 'node_0', 'db_0000', 'orders_0001'),
  ('app', 'orders', 2, 'node_0', 'db_0001', 'orders_0000'),
  ('app', 'orders', 3, 'node_0', 'db_0001', 'orders_0001')
on duplicate key update
  node_name = values(node_name),
  physical_schema = values(physical_schema),
  physical_table = values(physical_table),
  status = 'ACTIVE';

insert into mysql_cds.cds_index_def
  (logical_schema, logical_table, index_name, index_columns, unique_flag)
values
  ('app', 'orders', 'idx_user_id', 'user_id', 0)
on duplicate key update
  index_columns = values(index_columns),
  unique_flag = values(unique_flag),
  status = 'ACTIVE';
