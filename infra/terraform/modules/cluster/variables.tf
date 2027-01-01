variable "name" {
  description = "Name of the cluster."
  type        = string
}

variable "kubernetes_version" {
  description = "EKS version."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets for the nodes."
  type        = list(string)
}

variable "admin_cidrs" {
  description = "Address ranges that may reach the Kubernetes API."
  type        = list(string)
}

variable "instance_types" {
  description = "EC2 types for the nodes."
  type        = list(string)
}

variable "node_count" {
  description = "Size limits of the node group."
  type = object({
    min     = number
    desired = number
    max     = number
  })
}
