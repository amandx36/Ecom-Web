import Link from "next/link";

export default function OrderSuccessPage() {
    return (
        <main className="page-container">
            <h1>Order placed successfully</h1>
            <Link href="/" className="primary-btn">
                Continue Shopping
            </Link>
        </main>
    );
}