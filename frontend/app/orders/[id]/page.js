export const instant = false;

export default async function OrderDetailsPage({ params }) {
    const { id } = await params;

    return (
        <main className="page-container">
            <h1>Order Details</h1>
            <p>Order ID: {id}</p>
        </main>
    );
}