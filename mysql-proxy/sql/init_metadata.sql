create database if not exists mysql_cds;

create table if not exists mysql_cds.cds_table (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  route_type varchar(32) not null,
  route_column varchar(64) not null,
  shard_count int not null,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table)
);

create table if not exists mysql_cds.cds_shard (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  shard_id int not null,
  node_name varchar(64) not null,
  physical_schema varchar(64) not null,
  physical_table varchar(64) not null,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table, shard_id)
);

create table if not exists mysql_cds.cds_index_def (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_columns varchar(512) not null,
  unique_flag tinyint not null default 0,
  status varchar(16) not null default 'ACTIVE',
  primary key(logical_schema, logical_table, index_name)
);

create table if not exists mysql_cds.cds_global_index (
  logical_schema varchar(64) not null,
  logical_table varchar(64) not null,
  index_name varchar(64) not null,
  index_value_hash binary(32) not null,
  index_value varbinary(1024) not null,
  shard_id int not null,
  primary_key_hash binary(32) not null,
  primary_key_value varbinary(1024) not null,
  update_time timestamp not null default current_timestamp on update current_timestamp,
  primary key(logical_schema, logical_table, index_name, index_value_hash, primary_key_hash),
  key idx_pk(logical_schema, logical_table, primary_key_hash),
  key idx_shard(logical_schema, logical_table, shard_id)
);
