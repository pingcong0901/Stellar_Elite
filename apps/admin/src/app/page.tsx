"use client";
import { useEffect } from "react";
import { useAuth } from "@/lib/auth";

export default function Home() {
  const { loading, session } = useAuth();
  useEffect(() => {
    if (!loading) window.location.replace(session ? "/dashboard/" : "/login/");
  }, [loading, session]);
  return null;
}
