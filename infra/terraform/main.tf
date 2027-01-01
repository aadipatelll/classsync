# How ClassSync would run on AWS. This has been validated but never applied, because it would cost money.

data "aws_availability_zones" "available" {
  state = "available"
}

module "network" {
  source = "./modules/network"

  name     = var.name
  vpc_cidr = var.vpc_cidr
  zones    = slice(data.aws_availability_zones.available.names, 0, 2)
}

module "cluster" {
  source = "./modules/cluster"

  name               = var.name
  kubernetes_version = var.kubernetes_version
  subnet_ids         = module.network.private_subnet_ids
  admin_cidrs        = var.admin_cidrs
  instance_types     = var.node_instance_types
  node_count         = var.node_count
}

module "database" {
  source = "./modules/database"

  name                      = var.name
  vpc_id                    = module.network.vpc_id
  subnet_ids                = module.network.private_subnet_ids
  allowed_security_group_id = module.cluster.security_group_id
  instance_class            = var.database_instance_class
}

module "cache" {
  source = "./modules/cache"

  name                      = var.name
  vpc_id                    = module.network.vpc_id
  subnet_ids                = module.network.private_subnet_ids
  allowed_security_group_id = module.cluster.security_group_id
  node_type                 = var.cache_node_type
}

module "registry" {
  source = "./modules/registry"

  repositories = ["${var.name}-backend", "${var.name}-frontend"]
}
