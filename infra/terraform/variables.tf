variable "name" {
  description = "Prefix for the name of every resource."
  type        = string
  default     = "classsync"
}

variable "environment" {
  description = "Used in tags."
  type        = string
  default     = "production"
}

variable "region" {
  description = "AWS region."
  type        = string
  default     = "ca-central-1"
}

variable "vpc_cidr" {
  description = "Address range of the VPC. A /16 leaves room for the /20 subnets."
  type        = string
  default     = "10.20.0.0/16"
}

variable "kubernetes_version" {
  description = "EKS version. Check which versions AWS supports before applying."
  type        = string
  default     = "1.35"
}

variable "admin_cidrs" {
  description = "Address ranges that may reach the Kubernetes API from the internet, such as an office or VPN."
  type        = list(string)

  validation {
    condition     = length(var.admin_cidrs) > 0 && !contains(var.admin_cidrs, "0.0.0.0/0")
    error_message = "List specific address ranges. Do not open the Kubernetes API to the whole internet."
  }
}

variable "node_instance_types" {
  description = "EC2 types for the worker nodes."
  type        = list(string)
  default     = ["t3.large"]
}

variable "node_count" {
  description = "How many worker nodes to run."
  type = object({
    min     = number
    desired = number
    max     = number
  })
  default = { min = 2, desired = 2, max = 4 }
}

variable "database_instance_class" {
  description = "RDS instance size."
  type        = string
  default     = "db.t4g.small"
}

variable "cache_node_type" {
  description = "ElastiCache node size."
  type        = string
  default     = "cache.t4g.micro"
}
